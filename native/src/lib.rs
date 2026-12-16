//! Ferrum Hypernova Native Acceleration Library (ABI v3)
//!
//! Provides 0-ULP bit-exact IEEE-754 binary32 Perlin, multi-octave NoiseStack, and
//! SmearedPerlin volume evaluation with runtime x86_64 AVX2 (8-wide + 4-wide tail,
//! strict mul+add without FMA contraction so rounding matches JVM scalar float arithmetic
//! bit-for-bit) and portable scalar fallback.

use std::slice;

pub const ABI_VERSION: u32 = 3;

// Exact Mojang GradientNoise::GRADIENT table (16 entries).
const GRAD_X: [f32; 16] = [
    1.0, -1.0, 1.0, -1.0, 1.0, -1.0, 1.0, -1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, 0.0,
];
const GRAD_Y: [f32; 16] = [
    1.0, 1.0, -1.0, -1.0, 0.0, 0.0, 0.0, 0.0, 1.0, -1.0, 1.0, -1.0, 1.0, -1.0, 1.0, -1.0,
];
const GRAD_Z: [f32; 16] = [
    0.0, 0.0, 0.0, 0.0, 1.0, 1.0, -1.0, -1.0, 1.0, 1.0, -1.0, -1.0, 0.0, 1.0, 0.0, -1.0,
];

const ROUND_OFF: f64 = 33_554_432.0; // 1 << 25
// Exact Math.nextDown(16_777_216.0d)
const HALF_ROUND_OFF: f64 = f64::from_bits(0x416f_ffff_ffff_ffff);
// Exact (double) 1.0E-7f used by vanilla SmearedPerlinNoise#computeFudgeY
const SMEAR_EPSILON: f64 = 1.0000000116860974e-7;

#[inline(always)]
fn wrap(v: f64) -> f64 {
    if v >= -HALF_ROUND_OFF && v < HALF_ROUND_OFF {
        return v;
    }
    v - (v / ROUND_OFF + 0.5).floor() * ROUND_OFF
}

#[inline(always)]
fn mth_floor(v: f64) -> i32 {
    let i = v as i32;
    if v < (i as f64) {
        i - 1
    } else {
        i
    }
}

#[inline(always)]
fn smoothstep(t: f32) -> f32 {
    t * t * t * (t * (t * 6.0 - 15.0) + 10.0)
}

#[inline(always)]
fn lerp(d: f32, a: f32, b: f32) -> f32 {
    a + d * (b - a)
}

#[inline(always)]
fn lerp2(dx: f32, dy: f32, c00: f32, c10: f32, c01: f32, c11: f32) -> f32 {
    lerp(dy, lerp(dx, c00, c10), lerp(dx, c01, c11))
}

#[inline(always)]
fn lerp3(
    dx: f32,
    dy: f32,
    dz: f32,
    v000: f32,
    v100: f32,
    v010: f32,
    v110: f32,
    v001: f32,
    v101: f32,
    v011: f32,
    v111: f32,
) -> f32 {
    lerp(
        dz,
        lerp2(dx, dy, v000, v100, v010, v110),
        lerp2(dx, dy, v001, v101, v011, v111),
    )
}

#[inline(always)]
fn perm(perms: &[u8; 256], i: i32) -> i32 {
    perms[(i & 255) as usize] as i32
}

#[inline(always)]
fn grad_dot_xz(g: usize, dx: f32, dz: f32) -> f32 {
    GRAD_X[g] * dx + GRAD_Z[g] * dz
}

#[inline]
fn fill_y_axis(
    yi_arr: &mut [i32],
    yf_arr: &mut [f32],
    sy_arr: &mut [f32],
    offset_y: f64,
    fudge_y_scale: Option<f64>,
    min_y: i32,
    step_y: i32,
    y_scale: f64,
) {
    let size_y = yi_arr.len();
    match fudge_y_scale {
        None => {
            for y in 0..size_y {
                let by = min_y.wrapping_add((y as i32).wrapping_mul(step_y));
                let py = wrap((by as f64) * y_scale) + offset_y;
                let yi = mth_floor(py);
                let yf = (py - (yi as f64)) as f32;
                yi_arr[y] = yi;
                yf_arr[y] = yf;
                sy_arr[y] = smoothstep(yf);
            }
        }
        Some(fudge_scale) => {
            for y in 0..size_y {
                let by = min_y.wrapping_add((y as i32).wrapping_mul(step_y));
                let scaled_y = (by as f64) * y_scale;
                let py = wrap(scaled_y) + offset_y;
                let yi = mth_floor(py);
                let yf_d = py - (yi as f64);
                let clamped = if scaled_y >= 0.0 && scaled_y < yf_d {
                    scaled_y
                } else {
                    yf_d
                };
                let fudge = (mth_floor(clamped / fudge_scale + SMEAR_EPSILON) as f64) * fudge_scale;
                yi_arr[y] = yi;
                yf_arr[y] = (yf_d - fudge) as f32;
                sy_arr[y] = smoothstep(yf_d as f32);
            }
        }
    }
}

/// Core scalar 0-ULP evaluation over precomputed Y-axis arrays.
fn eval_prepared_scalar(
    out: &mut [f32],
    perms: &[u8; 256],
    yi_arr: &[i32],
    yf_arr: &[f32],
    sy_arr: &[f32],
    offset_x: f64,
    offset_z: f64,
    min_x: i32,
    min_z: i32,
    step_x: i32,
    step_z: i32,
    size_x: usize,
    size_z: usize,
    xz_scale: f64,
    amplitude: f32,
) {
    let size_y = yi_arr.len();
    let mut px0_stack = [0i32; 256];
    let mut px1_stack = [0i32; 256];
    let mut xf_stack = [0f32; 256];
    let mut sx_stack = [0f32; 256];
    let mut px0_heap;
    let mut px1_heap;
    let mut xf_heap;
    let mut sx_heap;
    let (px0_arr, px1_arr, xf_arr, sx_arr): (&mut [i32], &mut [i32], &mut [f32], &mut [f32]) =
        if size_x <= 256 {
            (
                &mut px0_stack[..size_x],
                &mut px1_stack[..size_x],
                &mut xf_stack[..size_x],
                &mut sx_stack[..size_x],
            )
        } else {
            px0_heap = vec![0i32; size_x];
            px1_heap = vec![0i32; size_x];
            xf_heap = vec![0f32; size_x];
            sx_heap = vec![0f32; size_x];
            (&mut px0_heap, &mut px1_heap, &mut xf_heap, &mut sx_heap)
        };

    for x in 0..size_x {
        let bx = min_x.wrapping_add((x as i32).wrapping_mul(step_x));
        let px = wrap((bx as f64) * xz_scale) + offset_x;
        let xi = mth_floor(px);
        let xf = (px - (xi as f64)) as f32;
        px0_arr[x] = perm(perms, xi);
        px1_arr[x] = perm(perms, xi + 1);
        xf_arr[x] = xf;
        sx_arr[x] = smoothstep(xf);
    }

    let mut idx = 0usize;
    for z in 0..size_z {
        let bz = min_z.wrapping_add((z as i32).wrapping_mul(step_z));
        let pz = wrap((bz as f64) * xz_scale) + offset_z;
        let zi = mth_floor(pz);
        let zf = (pz - (zi as f64)) as f32;
        let zf1 = zf - 1.0;
        let sz = smoothstep(zf);

        for x in 0..size_x {
            let p0 = px0_arr[x];
            let p1 = px1_arr[x];
            let xf = xf_arr[x];
            let xf1 = xf - 1.0;
            let sx = sx_arr[x];

            let mut last_yi = i32::MIN;
            let (mut d000, mut d100, mut d010, mut d110) = (0.0f32, 0.0f32, 0.0f32, 0.0f32);
            let (mut d001, mut d101, mut d011, mut d111) = (0.0f32, 0.0f32, 0.0f32, 0.0f32);
            let (mut g000, mut g100, mut g010, mut g110) = (0.0f32, 0.0f32, 0.0f32, 0.0f32);
            let (mut g001, mut g101, mut g011, mut g111) = (0.0f32, 0.0f32, 0.0f32, 0.0f32);

            for y in 0..size_y {
                let yi = yi_arr[y];
                let yf = yf_arr[y];
                let sy = sy_arr[y];

                if yi != last_yi {
                    let p00 = perm(perms, p0 + yi);
                    let p01 = perm(perms, p0 + yi + 1);
                    let p10 = perm(perms, p1 + yi);
                    let p11 = perm(perms, p1 + yi + 1);

                    let gi000 = (perm(perms, p00 + zi) & 15) as usize;
                    let gi100 = (perm(perms, p10 + zi) & 15) as usize;
                    let gi010 = (perm(perms, p01 + zi) & 15) as usize;
                    let gi110 = (perm(perms, p11 + zi) & 15) as usize;
                    let gi001 = (perm(perms, p00 + zi + 1) & 15) as usize;
                    let gi101 = (perm(perms, p10 + zi + 1) & 15) as usize;
                    let gi011 = (perm(perms, p01 + zi + 1) & 15) as usize;
                    let gi111 = (perm(perms, p11 + zi + 1) & 15) as usize;

                    d000 = grad_dot_xz(gi000, xf, zf);
                    g000 = GRAD_Y[gi000];
                    d100 = grad_dot_xz(gi100, xf1, zf);
                    g100 = GRAD_Y[gi100];
                    d010 = grad_dot_xz(gi010, xf, zf);
                    g010 = GRAD_Y[gi010];
                    d110 = grad_dot_xz(gi110, xf1, zf);
                    g110 = GRAD_Y[gi110];

                    d001 = grad_dot_xz(gi001, xf, zf1);
                    g001 = GRAD_Y[gi001];
                    d101 = grad_dot_xz(gi101, xf1, zf1);
                    g101 = GRAD_Y[gi101];
                    d011 = grad_dot_xz(gi011, xf, zf1);
                    g011 = GRAD_Y[gi011];
                    d111 = grad_dot_xz(gi111, xf1, zf1);
                    g111 = GRAD_Y[gi111];

                    last_yi = yi;
                }

                let yf1 = yf - 1.0;
                let n = lerp3(
                    sx,
                    sy,
                    sz,
                    d000 + g000 * yf,
                    d100 + g100 * yf,
                    d010 + g010 * yf1,
                    d110 + g110 * yf1,
                    d001 + g001 * yf,
                    d101 + g101 * yf,
                    d011 + g011 * yf1,
                    d111 + g111 * yf1,
                );
                out[idx] += amplitude * n;
                idx += 1;
            }
        }
    }
}

/// Runtime AVX2 8-wide + 4-wide SSE tail SIMD implementation over precomputed Y-axis arrays
/// (strict IEEE-754 mul+add without FMA contraction -> 0-ULP bit-exact!).
#[cfg(any(target_arch = "x86", target_arch = "x86_64"))]
#[target_feature(enable = "avx2")]
unsafe fn eval_prepared_avx2(
    out: &mut [f32],
    perms: &[u8; 256],
    yi_arr: &[i32],
    yf_arr: &[f32],
    sy_arr: &[f32],
    offset_x: f64,
    offset_z: f64,
    min_x: i32,
    min_z: i32,
    step_x: i32,
    step_z: i32,
    size_x: usize,
    size_z: usize,
    xz_scale: f64,
    amplitude: f32,
) {
    #[cfg(target_arch = "x86")]
    use std::arch::x86::*;
    #[cfg(target_arch = "x86_64")]
    use std::arch::x86_64::*;

    let size_y = yi_arr.len();
    let mut run_stack = [0u16; 512];
    let mut run_heap;
    let run_arr: &mut [u16] = if size_y <= 512 {
        &mut run_stack[..size_y]
    } else {
        run_heap = vec![0u16; size_y];
        &mut run_heap
    };

    // Precompute contiguous equal-yi run lengths ONCE per octave.
    let mut r_end = size_y;
    while r_end > 0 {
        let mut r_start = r_end - 1;
        let target_yi = *yi_arr.get_unchecked(r_start);
        while r_start > 0 && *yi_arr.get_unchecked(r_start - 1) == target_yi {
            r_start -= 1;
        }
        let len = (r_end - r_start).min(u16::MAX as usize) as u16;
        *run_arr.get_unchecked_mut(r_start) = len;
        r_end = r_start;
    }

    let mut px0_stack = [0i32; 256];
    let mut px1_stack = [0i32; 256];
    let mut xf_stack = [0f32; 256];
    let mut sx_stack = [0f32; 256];
    let mut px0_heap;
    let mut px1_heap;
    let mut xf_heap;
    let mut sx_heap;
    let (px0_arr, px1_arr, xf_arr, sx_arr): (&mut [i32], &mut [i32], &mut [f32], &mut [f32]) =
        if size_x <= 256 {
            (
                &mut px0_stack[..size_x],
                &mut px1_stack[..size_x],
                &mut xf_stack[..size_x],
                &mut sx_stack[..size_x],
            )
        } else {
            px0_heap = vec![0i32; size_x];
            px1_heap = vec![0i32; size_x];
            xf_heap = vec![0f32; size_x];
            sx_heap = vec![0f32; size_x];
            (&mut px0_heap, &mut px1_heap, &mut xf_heap, &mut sx_heap)
        };

    for x in 0..size_x {
        let bx = min_x.wrapping_add((x as i32).wrapping_mul(step_x));
        let px = wrap((bx as f64) * xz_scale) + offset_x;
        let xi = mth_floor(px);
        let xf = (px - (xi as f64)) as f32;
        px0_arr[x] = perm(perms, xi);
        px1_arr[x] = perm(perms, xi + 1);
        xf_arr[x] = xf;
        sx_arr[x] = smoothstep(xf);
    }

    let v_one = _mm256_set1_ps(1.0);
    let v_amp = _mm256_set1_ps(amplitude);
    let v4_one = _mm_set1_ps(1.0);
    let v4_amp = _mm_set1_ps(amplitude);
    let out_ptr = out.as_mut_ptr();
    let yf_ptr = yf_arr.as_ptr();
    let sy_ptr = sy_arr.as_ptr();

    let mut idx = 0usize;
    for z in 0..size_z {
        let bz = min_z.wrapping_add((z as i32).wrapping_mul(step_z));
        let pz = wrap((bz as f64) * xz_scale) + offset_z;
        let zi = mth_floor(pz);
        let zf = (pz - (zi as f64)) as f32;
        let zf1 = zf - 1.0;
        let sz = smoothstep(zf);
        let v_sz = _mm256_set1_ps(sz);
        let v4_sz = _mm_set1_ps(sz);

        for x in 0..size_x {
            let p0 = *px0_arr.get_unchecked(x);
            let p1 = *px1_arr.get_unchecked(x);
            let xf = *xf_arr.get_unchecked(x);
            let xf1 = xf - 1.0;
            let sx = *sx_arr.get_unchecked(x);
            let v_sx = _mm256_set1_ps(sx);
            let v4_sx = _mm_set1_ps(sx);

            let mut y = 0usize;
            while y < size_y {
                let yi = *yi_arr.get_unchecked(y);
                let run_len = (*run_arr.get_unchecked(y) as usize).max(1).min(size_y - y);

                let p00 = perm(perms, p0 + yi);
                let p01 = perm(perms, p0 + yi + 1);
                let p10 = perm(perms, p1 + yi);
                let p11 = perm(perms, p1 + yi + 1);

                let gi000 = (perm(perms, p00 + zi) & 15) as usize;
                let gi100 = (perm(perms, p10 + zi) & 15) as usize;
                let gi010 = (perm(perms, p01 + zi) & 15) as usize;
                let gi110 = (perm(perms, p11 + zi) & 15) as usize;
                let gi001 = (perm(perms, p00 + zi + 1) & 15) as usize;
                let gi101 = (perm(perms, p10 + zi + 1) & 15) as usize;
                let gi011 = (perm(perms, p01 + zi + 1) & 15) as usize;
                let gi111 = (perm(perms, p11 + zi + 1) & 15) as usize;

                let d000 = grad_dot_xz(gi000, xf, zf);
                let g000 = *GRAD_Y.get_unchecked(gi000);
                let d100 = grad_dot_xz(gi100, xf1, zf);
                let g100 = *GRAD_Y.get_unchecked(gi100);
                let d010 = grad_dot_xz(gi010, xf, zf);
                let g010 = *GRAD_Y.get_unchecked(gi010);
                let d110 = grad_dot_xz(gi110, xf1, zf);
                let g110 = *GRAD_Y.get_unchecked(gi110);

                let d001 = grad_dot_xz(gi001, xf, zf1);
                let g001 = *GRAD_Y.get_unchecked(gi001);
                let d101 = grad_dot_xz(gi101, xf1, zf1);
                let g101 = *GRAD_Y.get_unchecked(gi101);
                let d011 = grad_dot_xz(gi011, xf, zf1);
                let g011 = *GRAD_Y.get_unchecked(gi011);
                let d111 = grad_dot_xz(gi111, xf1, zf1);
                let g111 = *GRAD_Y.get_unchecked(gi111);

                let mut rem = run_len;
                if rem >= 8 {
                    let vd000 = _mm256_set1_ps(d000);
                    let vg000 = _mm256_set1_ps(g000);
                    let vd100 = _mm256_set1_ps(d100);
                    let vg100 = _mm256_set1_ps(g100);
                    let vd010 = _mm256_set1_ps(d010);
                    let vg010 = _mm256_set1_ps(g010);
                    let vd110 = _mm256_set1_ps(d110);
                    let vg110 = _mm256_set1_ps(g110);

                    let vd001 = _mm256_set1_ps(d001);
                    let vg001 = _mm256_set1_ps(g001);
                    let vd101 = _mm256_set1_ps(d101);
                    let vg101 = _mm256_set1_ps(g101);
                    let vd011 = _mm256_set1_ps(d011);
                    let vg011 = _mm256_set1_ps(g011);
                    let vd111 = _mm256_set1_ps(d111);
                    let vg111 = _mm256_set1_ps(g111);

                    while rem >= 8 {
                        let vyf = _mm256_loadu_ps(yf_ptr.add(y));
                        let vsy = _mm256_loadu_ps(sy_ptr.add(y));
                        let vyf1 = _mm256_sub_ps(vyf, v_one);

                        let v000 = _mm256_add_ps(vd000, _mm256_mul_ps(vg000, vyf));
                        let v100 = _mm256_add_ps(vd100, _mm256_mul_ps(vg100, vyf));
                        let v010 = _mm256_add_ps(vd010, _mm256_mul_ps(vg010, vyf1));
                        let v110 = _mm256_add_ps(vd110, _mm256_mul_ps(vg110, vyf1));

                        let x00 = _mm256_add_ps(v000, _mm256_mul_ps(v_sx, _mm256_sub_ps(v100, v000)));
                        let x10 = _mm256_add_ps(v010, _mm256_mul_ps(v_sx, _mm256_sub_ps(v110, v010)));
                        let y0 = _mm256_add_ps(x00, _mm256_mul_ps(vsy, _mm256_sub_ps(x10, x00)));

                        let v001 = _mm256_add_ps(vd001, _mm256_mul_ps(vg001, vyf));
                        let v101 = _mm256_add_ps(vd101, _mm256_mul_ps(vg101, vyf));
                        let v011 = _mm256_add_ps(vd011, _mm256_mul_ps(vg011, vyf1));
                        let v111 = _mm256_add_ps(vd111, _mm256_mul_ps(vg111, vyf1));

                        let x01 = _mm256_add_ps(v001, _mm256_mul_ps(v_sx, _mm256_sub_ps(v101, v001)));
                        let x11 = _mm256_add_ps(v011, _mm256_mul_ps(v_sx, _mm256_sub_ps(v111, v011)));
                        let y1 = _mm256_add_ps(x01, _mm256_mul_ps(vsy, _mm256_sub_ps(x11, x01)));

                        let n = _mm256_add_ps(y0, _mm256_mul_ps(v_sz, _mm256_sub_ps(y1, y0)));
                        let cur = _mm256_loadu_ps(out_ptr.add(idx));
                        let updated = _mm256_add_ps(cur, _mm256_mul_ps(v_amp, n));
                        _mm256_storeu_ps(out_ptr.add(idx), updated);

                        y += 8;
                        idx += 8;
                        rem -= 8;
                    }
                }

                // 4-wide VEX-encoded 128-bit SIMD step for higher-frequency runs (4..7) and 8-wide tails
                if rem >= 4 {
                    let vyf = _mm_loadu_ps(yf_ptr.add(y));
                    let vsy = _mm_loadu_ps(sy_ptr.add(y));
                    let vyf1 = _mm_sub_ps(vyf, v4_one);

                    let v000 = _mm_add_ps(_mm_set1_ps(d000), _mm_mul_ps(_mm_set1_ps(g000), vyf));
                    let v100 = _mm_add_ps(_mm_set1_ps(d100), _mm_mul_ps(_mm_set1_ps(g100), vyf));
                    let v010 = _mm_add_ps(_mm_set1_ps(d010), _mm_mul_ps(_mm_set1_ps(g010), vyf1));
                    let v110 = _mm_add_ps(_mm_set1_ps(d110), _mm_mul_ps(_mm_set1_ps(g110), vyf1));

                    let x00 = _mm_add_ps(v000, _mm_mul_ps(v4_sx, _mm_sub_ps(v100, v000)));
                    let x10 = _mm_add_ps(v010, _mm_mul_ps(v4_sx, _mm_sub_ps(v110, v010)));
                    let y0 = _mm_add_ps(x00, _mm_mul_ps(vsy, _mm_sub_ps(x10, x00)));

                    let v001 = _mm_add_ps(_mm_set1_ps(d001), _mm_mul_ps(_mm_set1_ps(g001), vyf));
                    let v101 = _mm_add_ps(_mm_set1_ps(d101), _mm_mul_ps(_mm_set1_ps(g101), vyf));
                    let v011 = _mm_add_ps(_mm_set1_ps(d011), _mm_mul_ps(_mm_set1_ps(g011), vyf1));
                    let v111 = _mm_add_ps(_mm_set1_ps(d111), _mm_mul_ps(_mm_set1_ps(g111), vyf1));

                    let x01 = _mm_add_ps(v001, _mm_mul_ps(v4_sx, _mm_sub_ps(v101, v001)));
                    let x11 = _mm_add_ps(v011, _mm_mul_ps(v4_sx, _mm_sub_ps(v111, v011)));
                    let y1 = _mm_add_ps(x01, _mm_mul_ps(vsy, _mm_sub_ps(x11, x01)));

                    let n = _mm_add_ps(y0, _mm_mul_ps(v4_sz, _mm_sub_ps(y1, y0)));
                    let cur = _mm_loadu_ps(out_ptr.add(idx));
                    let updated = _mm_add_ps(cur, _mm_mul_ps(v4_amp, n));
                    _mm_storeu_ps(out_ptr.add(idx), updated);

                    y += 4;
                    idx += 4;
                    rem -= 4;
                }

                while rem > 0 {
                    let yf = *yf_arr.get_unchecked(y);
                    let sy = *sy_arr.get_unchecked(y);
                    let yf1 = yf - 1.0;
                    let n = lerp3(
                        sx,
                        sy,
                        sz,
                        d000 + g000 * yf,
                        d100 + g100 * yf,
                        d010 + g010 * yf1,
                        d110 + g110 * yf1,
                        d001 + g001 * yf,
                        d101 + g101 * yf,
                        d011 + g011 * yf1,
                        d111 + g111 * yf1,
                    );
                    *out_ptr.add(idx) += amplitude * n;
                    y += 1;
                    idx += 1;
                    rem -= 1;
                }
            }
        }
    }
}

pub fn perlin_add_volume_scalar(
    out: &mut [f32],
    perms: &[u8; 256],
    offset_x: f64,
    offset_y: f64,
    offset_z: f64,
    fudge_y_scale: Option<f64>,
    min_x: i32,
    min_y: i32,
    min_z: i32,
    step_x: i32,
    step_y: i32,
    step_z: i32,
    size_x: usize,
    size_y: usize,
    size_z: usize,
    xz_scale: f64,
    y_scale: f64,
    amplitude: f32,
) {
    if size_x == 0 || size_y == 0 || size_z == 0 {
        return;
    }
    let mut yi_stack = [0i32; 512];
    let mut yf_stack = [0f32; 512];
    let mut sy_stack = [0f32; 512];
    let mut yi_heap;
    let mut yf_heap;
    let mut sy_heap;
    let (yi_arr, yf_arr, sy_arr): (&mut [i32], &mut [f32], &mut [f32]) = if size_y <= 512 {
        (&mut yi_stack[..size_y], &mut yf_stack[..size_y], &mut sy_stack[..size_y])
    } else {
        yi_heap = vec![0i32; size_y];
        yf_heap = vec![0f32; size_y];
        sy_heap = vec![0f32; size_y];
        (&mut yi_heap, &mut yf_heap, &mut sy_heap)
    };
    fill_y_axis(yi_arr, yf_arr, sy_arr, offset_y, fudge_y_scale, min_y, step_y, y_scale);
    eval_prepared_scalar(
        out, perms, yi_arr, yf_arr, sy_arr, offset_x, offset_z,
        min_x, min_z, step_x, step_z, size_x, size_z, xz_scale, amplitude,
    );
}

#[inline]
fn dispatch_perlin_add_volume(
    out: &mut [f32],
    perms: &[u8; 256],
    offset_x: f64,
    offset_y: f64,
    offset_z: f64,
    fudge_y_scale: Option<f64>,
    min_x: i32,
    min_y: i32,
    min_z: i32,
    step_x: i32,
    step_y: i32,
    step_z: i32,
    size_x: usize,
    size_y: usize,
    size_z: usize,
    xz_scale: f64,
    y_scale: f64,
    amplitude: f32,
) {
    if size_x == 0 || size_y == 0 || size_z == 0 {
        return;
    }
    let mut yi_stack = [0i32; 512];
    let mut yf_stack = [0f32; 512];
    let mut sy_stack = [0f32; 512];
    let mut yi_heap;
    let mut yf_heap;
    let mut sy_heap;
    let (yi_arr, yf_arr, sy_arr): (&mut [i32], &mut [f32], &mut [f32]) = if size_y <= 512 {
        (&mut yi_stack[..size_y], &mut yf_stack[..size_y], &mut sy_stack[..size_y])
    } else {
        yi_heap = vec![0i32; size_y];
        yf_heap = vec![0f32; size_y];
        sy_heap = vec![0f32; size_y];
        (&mut yi_heap, &mut yf_heap, &mut sy_heap)
    };
    fill_y_axis(yi_arr, yf_arr, sy_arr, offset_y, fudge_y_scale, min_y, step_y, y_scale);
    #[cfg(any(target_arch = "x86", target_arch = "x86_64"))]
    {
        if is_x86_feature_detected!("avx2") {
            unsafe {
                eval_prepared_avx2(
                    out, perms, yi_arr, yf_arr, sy_arr, offset_x, offset_z,
                    min_x, min_z, step_x, step_z, size_x, size_z, xz_scale, amplitude,
                );
            }
            return;
        }
    }
    eval_prepared_scalar(
        out, perms, yi_arr, yf_arr, sy_arr, offset_x, offset_z,
        min_x, min_z, step_x, step_z, size_x, size_z, xz_scale, amplitude,
    );
}

// ============================= C ABI EXPORTS =============================

#[no_mangle]
pub extern "C" fn ferrum_abi_version() -> u32 {
    ABI_VERSION
}

#[no_mangle]
pub extern "C" fn ferrum_cpu_features() -> u32 {
    #[allow(unused_mut)]
    let mut mask = 0u32;
    #[cfg(any(target_arch = "x86", target_arch = "x86_64"))]
    {
        if is_x86_feature_detected!("sse2") {
            mask |= 1 << 0;
        }
        if is_x86_feature_detected!("avx") {
            mask |= 1 << 1;
        }
        if is_x86_feature_detected!("avx2") {
            mask |= 1 << 2;
        }
        if is_x86_feature_detected!("fma") {
            mask |= 1 << 3;
        }
        if is_x86_feature_detected!("popcnt") {
            mask |= 1 << 4;
        }
    }
    #[cfg(target_arch = "aarch64")]
    {
        if std::arch::is_aarch64_feature_detected!("neon") {
            mask |= 1 << 5;
        }
    }
    mask
}

/// Evaluates a single PerlinNoise octave into `out[0..size_x*size_y*size_z]`.
#[no_mangle]
pub unsafe extern "C" fn ferrum_perlin_add_volume(
    out_ptr: *mut f32,
    out_len: i32,
    perms_ptr: *const u8,
    offset_x: f64,
    offset_y: f64,
    offset_z: f64,
    min_x: i32,
    min_y: i32,
    min_z: i32,
    step_x: i32,
    step_y: i32,
    step_z: i32,
    size_x: i32,
    size_y: i32,
    size_z: i32,
    xz_scale: f64,
    y_scale: f64,
    amplitude: f32,
) -> i32 {
    if out_ptr.is_null() || perms_ptr.is_null() || size_x < 0 || size_y < 0 || size_z < 0 || out_len < 0 {
        return -1;
    }
    let (sx, sy, sz) = (size_x as usize, size_y as usize, size_z as usize);
    let total = match sx.checked_mul(sy).and_then(|v| v.checked_mul(sz)) {
        Some(t) => t,
        None => return -2,
    };
    if total > out_len as usize {
        return -3;
    }
    if total == 0 {
        return 0;
    }
    let out = slice::from_raw_parts_mut(out_ptr, total);
    let perms: &[u8; 256] = match slice::from_raw_parts(perms_ptr, 256).try_into() {
        Ok(arr) => arr,
        Err(_) => return -4,
    };
    dispatch_perlin_add_volume(
        out, perms, offset_x, offset_y, offset_z, None,
        min_x, min_y, min_z, step_x, step_y, step_z,
        sx, sy, sz, xz_scale, y_scale, amplitude,
    );
    0
}

/// Evaluates a single SmearedPerlinNoise octave (ABI v3) with 0-ULP parity to vanilla `computeFudgeY`.
#[no_mangle]
pub unsafe extern "C" fn ferrum_smeared_perlin_add_volume(
    out_ptr: *mut f32,
    out_len: i32,
    perms_ptr: *const u8,
    offset_x: f64,
    offset_y: f64,
    offset_z: f64,
    fudge_y_scale: f64,
    min_x: i32,
    min_y: i32,
    min_z: i32,
    step_x: i32,
    step_y: i32,
    step_z: i32,
    size_x: i32,
    size_y: i32,
    size_z: i32,
    xz_scale: f64,
    y_scale: f64,
    amplitude: f32,
) -> i32 {
    if out_ptr.is_null() || perms_ptr.is_null() || size_x < 0 || size_y < 0 || size_z < 0 || out_len < 0 {
        return -1;
    }
    if fudge_y_scale == 0.0 || !fudge_y_scale.is_finite() {
        return -5;
    }
    let (sx, sy, sz) = (size_x as usize, size_y as usize, size_z as usize);
    let total = match sx.checked_mul(sy).and_then(|v| v.checked_mul(sz)) {
        Some(t) => t,
        None => return -2,
    };
    if total > out_len as usize {
        return -3;
    }
    if total == 0 {
        return 0;
    }
    let out = slice::from_raw_parts_mut(out_ptr, total);
    let perms: &[u8; 256] = match slice::from_raw_parts(perms_ptr, 256).try_into() {
        Ok(arr) => arr,
        Err(_) => return -4,
    };
    dispatch_perlin_add_volume(
        out, perms, offset_x, offset_y, offset_z, Some(fudge_y_scale),
        min_x, min_y, min_z, step_x, step_y, step_z,
        sx, sy, sz, xz_scale, y_scale, amplitude,
    );
    0
}

/// Evaluates an entire multi-octave NoiseStack::Perlin in ONE FFM boundary crossing.
#[no_mangle]
pub unsafe extern "C" fn ferrum_perlin_stack_add_volume(
    out_ptr: *mut f32,
    out_len: i32,
    layer_count: i32,
    perms_ptr: *const u8,
    offsets_ptr: *const f64,
    freqs_ptr: *const f64,
    amps_ptr: *const f32,
    min_x: i32,
    min_y: i32,
    min_z: i32,
    step_x: i32,
    step_y: i32,
    step_z: i32,
    size_x: i32,
    size_y: i32,
    size_z: i32,
    xz_scale: f64,
    y_scale: f64,
    base_amplitude: f32,
) -> i32 {
    if out_ptr.is_null()
        || perms_ptr.is_null()
        || offsets_ptr.is_null()
        || freqs_ptr.is_null()
        || amps_ptr.is_null()
        || layer_count < 0
        || size_x < 0
        || size_y < 0
        || size_z < 0
        || out_len < 0
    {
        return -1;
    }
    let lc = layer_count as usize;
    let (sx, sy, sz) = (size_x as usize, size_y as usize, size_z as usize);
    let total = match sx.checked_mul(sy).and_then(|v| v.checked_mul(sz)) {
        Some(t) => t,
        None => return -2,
    };
    if total > out_len as usize {
        return -3;
    }
    if total == 0 || lc == 0 {
        return 0;
    }

    let out = slice::from_raw_parts_mut(out_ptr, total);
    let perms_all = slice::from_raw_parts(perms_ptr, lc * 256);
    let offsets = slice::from_raw_parts(offsets_ptr, lc * 3);
    let freqs = slice::from_raw_parts(freqs_ptr, lc);
    let amps = slice::from_raw_parts(amps_ptr, lc);

    for i in 0..lc {
        let perms: &[u8; 256] = match perms_all[i * 256..(i + 1) * 256].try_into() {
            Ok(a) => a,
            Err(_) => return -4,
        };
        let freq = freqs[i];
        let amp = base_amplitude * amps[i];
        let ox = offsets[i * 3];
        let oy = offsets[i * 3 + 1];
        let oz = offsets[i * 3 + 2];
        dispatch_perlin_add_volume(
            out, perms, ox, oy, oz, None,
            min_x, min_y, min_z, step_x, step_y, step_z,
            sx, sy, sz, xz_scale * freq, y_scale * freq, amp,
        );
    }
    0
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_perms(seed: u64) -> [u8; 256] {
        let mut p = [0u8; 256];
        for i in 0..256 {
            p[i] = i as u8;
        }
        let mut s = seed;
        for i in 0..256 {
            s = s.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
            let j = i + ((s >> 33) as usize % (256 - i));
            p.swap(i, j);
        }
        p
    }

    #[test]
    fn avx2_and_sse_tail_match_scalar_zero_ulp() {
        let perms = make_perms(20260401);
        let cases = [
            (-64, -64, 128, 4, 4, 4, 5, 49, 5, 0.015625, 0.0078125, 0.5f32),
            (0, -64, 0, 1, 1, 1, 16, 33, 16, 0.00390625, 0.00390625, 1.25f32),
            (33_554_400, 10, -33_554_400, 4, 8, 4, 5, 17, 5, 1.0, 0.25, -0.75f32),
            (13, 7, -9, 1, 1, 1, 3, 1, 3, 0.5, 0.5, 1.0f32),
            (100, -32, 200, 2, 1, 2, 7, 13, 7, 0.0625, 0.1875, 0.125f32), // exercises 4-wide tail
            (0, 0, 0, 1, 1, 1, 4, 6, 4, 0.125, 0.125, 0.875f32),         // run_len = 6
        ];

        for (ci, &(mx, my, mz, stx, sty, stz, sx, sy, sz, xzs, ys, amp)) in cases.iter().enumerate() {
            let n = sx * sy * sz;
            for fudge in [None, Some(0.125), Some(0.5), Some(1.0)] {
                let mut ref_buf = vec![0.125f32; n];
                let mut simd_buf = vec![0.125f32; n];
                perlin_add_volume_scalar(
                    &mut ref_buf, &perms, 123.456, 78.912, 234.567, fudge,
                    mx, my, mz, stx, sty, stz, sx, sy, sz, xzs, ys, amp,
                );
                dispatch_perlin_add_volume(
                    &mut simd_buf, &perms, 123.456, 78.912, 234.567, fudge,
                    mx, my, mz, stx, sty, stz, sx, sy, sz, xzs, ys, amp,
                );
                for i in 0..n {
                    assert_eq!(
                        ref_buf[i].to_bits(),
                        simd_buf[i].to_bits(),
                        "0-ULP mismatch in case {ci} fudge={fudge:?} index {i}"
                    );
                }
            }
        }
    }

    #[test]
    fn bounds_validation_rejects_invalid_inputs() {
        let perms = make_perms(1);
        let mut buf = [0.0f32; 4];
        unsafe {
            assert_eq!(ferrum_abi_version(), 3);
            assert_eq!(
                ferrum_perlin_add_volume(std::ptr::null_mut(), 4, perms.as_ptr(), 0.0, 0.0, 0.0, 0, 0, 0, 1, 1, 1, 2, 2, 1, 1.0, 1.0, 1.0),
                -1
            );
            assert_eq!(
                ferrum_perlin_add_volume(buf.as_mut_ptr(), 4, perms.as_ptr(), 0.0, 0.0, 0.0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 1.0, 1.0, 1.0),
                -3
            );
            assert_eq!(
                ferrum_perlin_add_volume(buf.as_mut_ptr(), 4, perms.as_ptr(), 0.0, 0.0, 0.0, 0, 0, 0, 1, 1, 1, 2, 2, 1, 1.0, 1.0, 1.0),
                0
            );
            assert_eq!(
                ferrum_smeared_perlin_add_volume(buf.as_mut_ptr(), 4, perms.as_ptr(), 0.0, 0.0, 0.0, 0.0, 0, 0, 0, 1, 1, 1, 2, 2, 1, 1.0, 1.0, 1.0),
                -5
            );
            assert_eq!(
                ferrum_smeared_perlin_add_volume(buf.as_mut_ptr(), 4, perms.as_ptr(), 0.0, 0.0, 0.0, f64::NAN, 0, 0, 0, 1, 1, 1, 2, 2, 1, 1.0, 1.0, 1.0),
                -5
            );
            assert_eq!(
                ferrum_smeared_perlin_add_volume(buf.as_mut_ptr(), 4, perms.as_ptr(), 0.0, 0.0, 0.0, 0.25, 0, 0, 0, 1, 1, 1, 2, 2, 1, 1.0, 1.0, 1.0),
                0
            );
        }
    }
}
