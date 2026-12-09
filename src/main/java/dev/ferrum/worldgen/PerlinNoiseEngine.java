package dev.ferrum.worldgen;

import dev.ferrum.adaptive.AdaptiveExecutionEngine;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.nativebridge.NativeBridge;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * 0-ULP bit-exact 3D Perlin & multi-octave NoiseStack volume engine.
 * Dispatches dynamically via AdaptiveExecutionEngine between:
 *  - Rust FFM AVX2 SIMD kernel (single safepoint-safe off-heap scratch downcall for all octaves)
 *  - Precomputed-axis inline-gradient Java fast path (zero Gradient record dispatch)
 */
public final class PerlinNoiseEngine {
    public static final float[] GRAD_X = {
            1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f, 0f, 0f, 0f, 0f, 1f, 0f, -1f, 0f
    };
    public static final float[] GRAD_Y = {
            1f, 1f, -1f, -1f, 0f, 0f, 0f, 0f, 1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f
    };
    public static final float[] GRAD_Z = {
            0f, 0f, 0f, 0f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, -1f, 0f, 1f, 0f, -1f
    };

    private static final double ROUND_OFF = 33_554_432.0;
    private static final double HALF_ROUND_OFF = Math.nextDown(16_777_216.0);

    private static final class AxisScratch {
        int[] yi = new int[128];
        float[] yf = new float[128];
        float[] sy = new float[128];
        int[] px0 = new int[64];
        int[] px1 = new int[64];
        float[] xf = new float[64];
        float[] sx = new float[64];

        void ensureY(int n) {
            if (yi.length < n) {
                int cap = Math.max(n, yi.length << 1);
                yi = new int[cap];
                yf = new float[cap];
                sy = new float[cap];
            }
        }

        void ensureX(int n) {
            if (px0.length < n) {
                int cap = Math.max(n, px0.length << 1);
                px0 = new int[cap];
                px1 = new int[cap];
                xf = new float[cap];
                sx = new float[cap];
            }
        }
    }

    private static final ThreadLocal<AxisScratch> AXIS_SCRATCH = ThreadLocal.withInitial(AxisScratch::new);

    /**
     * Immutable packed representation of an all-Perlin NoiseStack.
     * Off-heap buffers live in Arena.ofAuto() so they are automatically reclaimed by GC if a world unloads.
     */
    public static final class PackedPerlinStack {
        public final int layerCount;
        public final byte[][] permsJava;
        public final double[] offsetX;
        public final double[] offsetY;
        public final double[] offsetZ;
        public final double[] freqs;
        public final float[] amps;

        // Packed off-heap layout for single-call Rust FFM execution
        public final MemorySegment permsSeg;
        public final MemorySegment offsetsSeg;
        public final MemorySegment freqsSeg;
        public final MemorySegment ampsSeg;

        public PackedPerlinStack(
                byte[][] permsJava,
                double[] offsetX,
                double[] offsetY,
                double[] offsetZ,
                double[] freqs,
                float[] amps
        ) {
            this.layerCount = permsJava.length;
            this.permsJava = permsJava;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.offsetZ = offsetZ;
            this.freqs = freqs;
            this.amps = amps;

            Arena auto = Arena.ofAuto();
            this.permsSeg = auto.allocate((long) layerCount * 256L, 64L);
            this.offsetsSeg = auto.allocate((long) layerCount * 3L * 8L, 64L);
            this.freqsSeg = auto.allocate((long) layerCount * 8L, 64L);
            this.ampsSeg = auto.allocate((long) layerCount * 4L, 64L);

            for (int i = 0; i < layerCount; i++) {
                MemorySegment.copy(permsJava[i], 0, this.permsSeg, ValueLayout.JAVA_BYTE, (long) i * 256L, 256);
                this.offsetsSeg.setAtIndex(ValueLayout.JAVA_DOUBLE, (long) i * 3L, offsetX[i]);
                this.offsetsSeg.setAtIndex(ValueLayout.JAVA_DOUBLE, (long) i * 3L + 1L, offsetY[i]);
                this.offsetsSeg.setAtIndex(ValueLayout.JAVA_DOUBLE, (long) i * 3L + 2L, offsetZ[i]);
                this.freqsSeg.setAtIndex(ValueLayout.JAVA_DOUBLE, i, freqs[i]);
                this.ampsSeg.setAtIndex(ValueLayout.JAVA_FLOAT, i, amps[i]);
            }
        }
    }

    private PerlinNoiseEngine() {}

    public static void addStackVolume(
            PackedPerlinStack stack,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float baseAmplitude
    ) {
        int totalSamples = sizeX * sizeY * sizeZ;
        if (totalSamples <= 0 || stack.layerCount <= 0) {
            return;
        }

        FerrumKernel kernel = FerrumKernel.getOrNull();
        NativeBridge bridge = kernel != null ? kernel.nativeBridge() : null;
        AdaptiveExecutionEngine adaptive = kernel != null ? kernel.adaptive() : null;
        boolean nativeOk = bridge != null && bridge.isLoaded();

        int workUnits = totalSamples * stack.layerCount;
        int bucket = AdaptiveExecutionEngine.bucketForSamples(workUnits);
        int token = adaptive != null
                ? adaptive.beginDispatch(bucket, nativeOk)
                : (nativeOk && workUnits >= 256 ? 1 : 0);

        boolean useNative = (token == 1 || token == 3);
        boolean timed = (token == 2 || token == 3);
        long t0 = timed ? System.nanoTime() : 0L;

        if (useNative) {
            boolean ok = bridge.addPerlinStackVolume(
                    out, stack.layerCount,
                    stack.permsSeg, stack.offsetsSeg, stack.freqsSeg, stack.ampsSeg,
                    minX, minY, minZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ,
                    xzScale, yScale, baseAmplitude
            );
            if (ok) {
                if (timed) {
                    adaptive.recordSample(bucket, AdaptiveExecutionEngine.Strategy.NATIVE_SIMD, System.nanoTime() - t0);
                }
                return;
            }
        }

        addStackVolumeJavaFast(stack, out, minX, minY, minZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ, xzScale, yScale, baseAmplitude);
        if (timed && !useNative) {
            adaptive.recordSample(bucket, AdaptiveExecutionEngine.Strategy.JAVA_FAST, System.nanoTime() - t0);
        }
    }

    public static void addSingleVolume(
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        int totalSamples = sizeX * sizeY * sizeZ;
        if (totalSamples <= 0) {
            return;
        }
        FerrumKernel kernel = FerrumKernel.getOrNull();
        NativeBridge bridge = kernel != null ? kernel.nativeBridge() : null;
        AdaptiveExecutionEngine adaptive = kernel != null ? kernel.adaptive() : null;
        boolean nativeOk = bridge != null && bridge.isLoaded();

        int bucket = AdaptiveExecutionEngine.bucketForSamples(totalSamples);
        int token = adaptive != null
                ? adaptive.beginDispatch(bucket, nativeOk)
                : (nativeOk && totalSamples >= 256 ? 1 : 0);

        boolean useNative = (token == 1 || token == 3);
        boolean timed = (token == 2 || token == 3);
        long t0 = timed ? System.nanoTime() : 0L;

        if (useNative) {
            boolean ok = bridge.addPerlinVolume(
                    out, perms, offsetX, offsetY, offsetZ,
                    minX, minY, minZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ,
                    xzScale, yScale, amplitude
            );
            if (ok) {
                if (timed) {
                    adaptive.recordSample(bucket, AdaptiveExecutionEngine.Strategy.NATIVE_SIMD, System.nanoTime() - t0);
                }
                return;
            }
        }

        addVolumeJavaFast(perms, offsetX, offsetY, offsetZ, out, minX, minY, minZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ, xzScale, yScale, amplitude);
        if (timed && !useNative) {
            adaptive.recordSample(bucket, AdaptiveExecutionEngine.Strategy.JAVA_FAST, System.nanoTime() - t0);
        }
    }

    public static void addSmearedVolume(
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            double fudgeYScale,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        int totalSamples = sizeX * sizeY * sizeZ;
        if (totalSamples <= 0) {
            return;
        }
        FerrumKernel kernel = FerrumKernel.getOrNull();
        NativeBridge bridge = kernel != null ? kernel.nativeBridge() : null;
        AdaptiveExecutionEngine adaptive = kernel != null ? kernel.adaptive() : null;
        boolean nativeOk = bridge != null && bridge.isLoaded();

        int bucket = AdaptiveExecutionEngine.bucketForSamples(totalSamples);
        int token = adaptive != null
                ? adaptive.beginDispatch(bucket, nativeOk)
                : (nativeOk && totalSamples >= 256 ? 1 : 0);

        boolean useNative = (token == 1 || token == 3);
        boolean timed = (token == 2 || token == 3);
        long t0 = timed ? System.nanoTime() : 0L;

        if (useNative) {
            boolean ok = bridge.addSmearedPerlinVolume(
                    out, perms, offsetX, offsetY, offsetZ, fudgeYScale,
                    minX, minY, minZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ,
                    xzScale, yScale, amplitude
            );
            if (ok) {
                if (timed) {
                    adaptive.recordSample(bucket, AdaptiveExecutionEngine.Strategy.NATIVE_SIMD, System.nanoTime() - t0);
                }
                return;
            }
        }

        addSmearedVolumeJavaFast(perms, offsetX, offsetY, offsetZ, fudgeYScale, out,
                minX, minY, minZ, stepX, stepY, stepZ, sizeX, sizeY, sizeZ, xzScale, yScale, amplitude);
        if (timed && !useNative) {
            adaptive.recordSample(bucket, AdaptiveExecutionEngine.Strategy.JAVA_FAST, System.nanoTime() - t0);
        }
    }

    public static void addStackVolumeJavaFast(
            PackedPerlinStack stack,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float baseAmplitude
    ) {
        for (int i = 0; i < stack.layerCount; i++) {
            double freq = stack.freqs[i];
            addVolumeJavaFast(
                    stack.permsJava[i],
                    stack.offsetX[i], stack.offsetY[i], stack.offsetZ[i],
                    out,
                    minX, minY, minZ,
                    stepX, stepY, stepZ,
                    sizeX, sizeY, sizeZ,
                    xzScale * freq, yScale * freq,
                    baseAmplitude * stack.amps[i]
            );
        }
    }

    /**
     * 0-ULP bit-exact optimized Java implementation of PerlinNoise#addToVolume.
     * Precomputes X and Y axis coordinates/smoothsteps once per volume instead of redundantly
     * inside nested loops, and uses flat primitive gradient arrays instead of Gradient records.
     */
    public static void addVolumeJavaFast(
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return;
        }
        AxisScratch scratch = AXIS_SCRATCH.get();
        scratch.ensureY(sizeY);
        scratch.ensureX(sizeX);

        int[] yiArr = scratch.yi;
        float[] yfArr = scratch.yf;
        float[] syArr = scratch.sy;
        for (int y = 0; y < sizeY; y++) {
            double py = wrap((double) (minY + y * stepY) * yScale) + offsetY;
            int yi = floor(py);
            float yf = (float) (py - (double) yi);
            yiArr[y] = yi;
            yfArr[y] = yf;
            syArr[y] = smoothstep(yf);
        }
        addPreparedVolumeJavaFast(scratch, perms, offsetX, offsetZ, out, minX, minZ, stepX, stepZ, sizeX, sizeY, sizeZ, xzScale, amplitude);
    }

    /**
     * Exact 0-ULP smeared 3D Perlin volume evaluation matching {@code SmearedPerlinNoise#addToVolume}.
     * Precomputes {@code computeFudgeY} (including its double division) once per Y slice instead of
     * repeating it {@code sizeX * sizeZ} times inside the inner loop, and removes {@code Gradient}
     * record indirection.
     */
    public static void addSmearedVolumeJavaFast(
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            double fudgeYScale,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            return;
        }
        AxisScratch scratch = AXIS_SCRATCH.get();
        scratch.ensureY(sizeY);
        scratch.ensureX(sizeX);

        int[] yiArr = scratch.yi;
        float[] yfArr = scratch.yf;
        float[] syArr = scratch.sy;
        for (int y = 0; y < sizeY; y++) {
            double scaledY = (double) (minY + y * stepY) * yScale;
            double py = wrap(scaledY) + offsetY;
            int yi = floor(py);
            double yfD = py - (double) yi;
            double clamped = (scaledY >= 0.0 && scaledY < yfD) ? scaledY : yfD;
            double fudge = (double) floor(clamped / fudgeYScale + 1.0000000116860974E-7) * fudgeYScale;
            yiArr[y] = yi;
            yfArr[y] = (float) (yfD - fudge);
            syArr[y] = smoothstep((float) yfD);
        }
        addPreparedVolumeJavaFast(scratch, perms, offsetX, offsetZ, out, minX, minZ, stepX, stepZ, sizeX, sizeY, sizeZ, xzScale, amplitude);
    }

    private static void addPreparedVolumeJavaFast(
            AxisScratch scratch,
            byte[] perms,
            double offsetX, double offsetZ,
            float[] out,
            int minX, int minZ,
            int stepX, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, float amplitude
    ) {
        int[] yiArr = scratch.yi;
        float[] yfArr = scratch.yf;
        float[] syArr = scratch.sy;

        int[] px0Arr = scratch.px0;
        int[] px1Arr = scratch.px1;
        float[] xfArr = scratch.xf;
        float[] sxArr = scratch.sx;
        for (int x = 0; x < sizeX; x++) {
            double px = wrap((double) (minX + x * stepX) * xzScale) + offsetX;
            int xi = floor(px);
            float xf = (float) (px - (double) xi);
            px0Arr[x] = perms[xi & 255] & 255;
            px1Arr[x] = perms[(xi + 1) & 255] & 255;
            xfArr[x] = xf;
            sxArr[x] = smoothstep(xf);
        }

        int idx = 0;
        for (int z = 0; z < sizeZ; z++) {
            double pz = wrap((double) (minZ + z * stepZ) * xzScale) + offsetZ;
            int zi = floor(pz);
            float zf = (float) (pz - (double) zi);
            float zf1 = zf - 1.0f;
            float sz = smoothstep(zf);

            for (int x = 0; x < sizeX; x++) {
                int p0 = px0Arr[x];
                int p1 = px1Arr[x];
                float xf = xfArr[x];
                float xf1 = xf - 1.0f;
                float sx = sxArr[x];

                int lastYi = Integer.MIN_VALUE;
                float d000 = 0f, d100 = 0f, d010 = 0f, d110 = 0f;
                float d001 = 0f, d101 = 0f, d011 = 0f, d111 = 0f;
                float g000 = 0f, g100 = 0f, g010 = 0f, g110 = 0f;
                float g001 = 0f, g101 = 0f, g011 = 0f, g111 = 0f;

                for (int y = 0; y < sizeY; y++) {
                    int yi = yiArr[y];
                    float yf = yfArr[y];
                    float sy = syArr[y];

                    if (yi != lastYi) {
                        int p00 = perms[(p0 + yi) & 255] & 255;
                        int p01 = perms[(p0 + yi + 1) & 255] & 255;
                        int p10 = perms[(p1 + yi) & 255] & 255;
                        int p11 = perms[(p1 + yi + 1) & 255] & 255;

                        int gi000 = perms[(p00 + zi) & 255] & 15;
                        int gi100 = perms[(p10 + zi) & 255] & 15;
                        int gi010 = perms[(p01 + zi) & 255] & 15;
                        int gi110 = perms[(p11 + zi) & 255] & 15;
                        int gi001 = perms[(p00 + zi + 1) & 255] & 15;
                        int gi101 = perms[(p10 + zi + 1) & 255] & 15;
                        int gi011 = perms[(p01 + zi + 1) & 255] & 15;
                        int gi111 = perms[(p11 + zi + 1) & 255] & 15;

                        d000 = GRAD_X[gi000] * xf + GRAD_Z[gi000] * zf;   g000 = GRAD_Y[gi000];
                        d100 = GRAD_X[gi100] * xf1 + GRAD_Z[gi100] * zf;  g100 = GRAD_Y[gi100];
                        d010 = GRAD_X[gi010] * xf + GRAD_Z[gi010] * zf;   g010 = GRAD_Y[gi010];
                        d110 = GRAD_X[gi110] * xf1 + GRAD_Z[gi110] * zf;  g110 = GRAD_Y[gi110];

                        d001 = GRAD_X[gi001] * xf + GRAD_Z[gi001] * zf1;  g001 = GRAD_Y[gi001];
                        d101 = GRAD_X[gi101] * xf1 + GRAD_Z[gi101] * zf1; g101 = GRAD_Y[gi101];
                        d011 = GRAD_X[gi011] * xf + GRAD_Z[gi011] * zf1;  g011 = GRAD_Y[gi011];
                        d111 = GRAD_X[gi111] * xf1 + GRAD_Z[gi111] * zf1; g111 = GRAD_Y[gi111];

                        lastYi = yi;
                    }

                    float yf1 = yf - 1.0f;
                    float v000 = d000 + g000 * yf;
                    float v100 = d100 + g100 * yf;
                    float v010 = d010 + g010 * yf1;
                    float v110 = d110 + g110 * yf1;
                    float v001 = d001 + g001 * yf;
                    float v101 = d101 + g101 * yf;
                    float v011 = d011 + g011 * yf1;
                    float v111 = d111 + g111 * yf1;

                    float x00 = v000 + sx * (v100 - v000);
                    float x10 = v010 + sx * (v110 - v010);
                    float y0 = x00 + sy * (x10 - x00);

                    float x01 = v001 + sx * (v101 - v001);
                    float x11 = v011 + sx * (v111 - v011);
                    float y1 = x01 + sy * (x11 - x01);

                    float n = y0 + sz * (y1 - y0);
                    out[idx++] += amplitude * n;
                }
            }
        }
    }

    /**
     * Exact 0-ULP scalar 3D Perlin point evaluation without Gradient record indirection.
     */
    public static float samplePointFast(byte[] perms, double offsetX, double offsetY, double offsetZ, double x, double y, double z) {
        double px = wrap(x) + offsetX;
        double py = wrap(y) + offsetY;
        double pz = wrap(z) + offsetZ;
        int xi = floor(px);
        int yi = floor(py);
        int zi = floor(pz);
        float xf = (float) (px - (double) xi);
        float yf = (float) (py - (double) yi);
        float zf = (float) (pz - (double) zi);

        int p0 = perms[xi & 255] & 255;
        int p1 = perms[(xi + 1) & 255] & 255;
        int p00 = perms[(p0 + yi) & 255] & 255;
        int p01 = perms[(p0 + yi + 1) & 255] & 255;
        int p10 = perms[(p1 + yi) & 255] & 255;
        int p11 = perms[(p1 + yi + 1) & 255] & 255;

        float xf1 = xf - 1.0f;
        float yf1 = yf - 1.0f;
        float zf1 = zf - 1.0f;

        float v000 = gradDot(perms[(p00 + zi) & 255] & 15, xf, yf, zf);
        float v100 = gradDot(perms[(p10 + zi) & 255] & 15, xf1, yf, zf);
        float v010 = gradDot(perms[(p01 + zi) & 255] & 15, xf, yf1, zf);
        float v110 = gradDot(perms[(p11 + zi) & 255] & 15, xf1, yf1, zf);
        float v001 = gradDot(perms[(p00 + zi + 1) & 255] & 15, xf, yf, zf1);
        float v101 = gradDot(perms[(p10 + zi + 1) & 255] & 15, xf1, yf, zf1);
        float v011 = gradDot(perms[(p01 + zi + 1) & 255] & 15, xf, yf1, zf1);
        float v111 = gradDot(perms[(p11 + zi + 1) & 255] & 15, xf1, yf1, zf1);

        float sx = smoothstep(xf);
        float sy = smoothstep(yf);
        float sz = smoothstep(zf);

        float x00 = v000 + sx * (v100 - v000);
        float x10 = v010 + sx * (v110 - v010);
        float y0 = x00 + sy * (x10 - x00);

        float x01 = v001 + sx * (v101 - v001);
        float x11 = v011 + sx * (v111 - v011);
        float y1 = x01 + sy * (x11 - x01);
        return y0 + sz * (y1 - y0);
    }

    /**
     * Exact 0-ULP scalar smeared 3D Perlin point evaluation matching {@code SmearedPerlinNoise#get}.
     */
    public static float sampleSmearedPointFast(
            byte[] perms,
            double offsetX, double offsetY, double offsetZ,
            double fudgeYScale,
            double x, double y, double z
    ) {
        double px = wrap(x) + offsetX;
        double py = wrap(y) + offsetY;
        double pz = wrap(z) + offsetZ;
        int xi = floor(px);
        int yi = floor(py);
        int zi = floor(pz);
        float xf = (float) (px - (double) xi);
        double yfD = py - (double) yi;
        float zf = (float) (pz - (double) zi);
        double clamped = (y >= 0.0 && y < yfD) ? y : yfD;
        double fudge = (double) floor(clamped / fudgeYScale + 1.0000000116860974E-7) * fudgeYScale;
        float yf = (float) (yfD - fudge);

        int p0 = perms[xi & 255] & 255;
        int p1 = perms[(xi + 1) & 255] & 255;
        int p00 = perms[(p0 + yi) & 255] & 255;
        int p01 = perms[(p0 + yi + 1) & 255] & 255;
        int p10 = perms[(p1 + yi) & 255] & 255;
        int p11 = perms[(p1 + yi + 1) & 255] & 255;

        float xf1 = xf - 1.0f;
        float yf1 = yf - 1.0f;
        float zf1 = zf - 1.0f;

        float v000 = gradDot(perms[(p00 + zi) & 255] & 15, xf, yf, zf);
        float v100 = gradDot(perms[(p10 + zi) & 255] & 15, xf1, yf, zf);
        float v010 = gradDot(perms[(p01 + zi) & 255] & 15, xf, yf1, zf);
        float v110 = gradDot(perms[(p11 + zi) & 255] & 15, xf1, yf1, zf);
        float v001 = gradDot(perms[(p00 + zi + 1) & 255] & 15, xf, yf, zf1);
        float v101 = gradDot(perms[(p10 + zi + 1) & 255] & 15, xf1, yf, zf1);
        float v011 = gradDot(perms[(p01 + zi + 1) & 255] & 15, xf, yf1, zf1);
        float v111 = gradDot(perms[(p11 + zi + 1) & 255] & 15, xf1, yf1, zf1);

        float sx = smoothstep(xf);
        float sy = smoothstep((float) yfD);
        float sz = smoothstep(zf);

        float x00 = v000 + sx * (v100 - v000);
        float x10 = v010 + sx * (v110 - v010);
        float y0 = x00 + sy * (x10 - x00);

        float x01 = v001 + sx * (v101 - v001);
        float x11 = v011 + sx * (v111 - v011);
        float y1 = x01 + sy * (x11 - x01);
        return y0 + sz * (y1 - y0);
    }

    private static float gradDot(int g, float x, float y, float z) {
        return GRAD_X[g] * x + GRAD_Y[g] * y + GRAD_Z[g] * z;
    }

    private static double wrap(double v) {
        if (v >= -HALF_ROUND_OFF && v < HALF_ROUND_OFF) {
            return v;
        }
        return v - Math.floor(v / ROUND_OFF + 0.5) * ROUND_OFF;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < (double) i ? i - 1 : i;
    }

    private static float smoothstep(float t) {
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }
}
