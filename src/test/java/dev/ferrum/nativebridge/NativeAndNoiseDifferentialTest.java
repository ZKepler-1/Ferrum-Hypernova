package dev.ferrum.nativebridge;

import dev.ferrum.adaptive.AdaptiveExecutionEngine;
import dev.ferrum.hardware.HardwareCapabilities;
import dev.ferrum.scheduler.EntropyScheduler;
import dev.ferrum.worldgen.PerlinNoiseEngine;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Differential verification of Java reference Perlin vs Java fast-path vs Rust FFM AVX2 SIMD,
 * plus fallback behavior, AdaptiveExecutionEngine hysteresis/rollback, and EntropyScheduler.
 */
class NativeAndNoiseDifferentialTest {

    private static byte[] makePerms(long seed) {
        byte[] p = new byte[256];
        for (int i = 0; i < 256; i++) p[i] = (byte) i;
        Random rng = new Random(seed);
        for (int i = 0; i < 256; i++) {
            int j = i + rng.nextInt(256 - i);
            byte tmp = p[i];
            p[i] = p[j];
            p[j] = tmp;
        }
        return p;
    }

    /**
     * Exact vanilla Minecraft 26.3 reference algorithm (no precomputed tables, literal nested loops).
     */
    private static void vanillaReferenceAddToVolume(
            byte[] perms, double ox, double oy, double oz,
            float[] out,
            int minX, int minY, int minZ,
            int stepX, int stepY, int stepZ,
            int sizeX, int sizeY, int sizeZ,
            double xzScale, double yScale, float amplitude
    ) {
        double halfRoundOff = Math.nextDown(16_777_216.0);
        int idx = 0;
        for (int z = 0; z < sizeZ; z++) {
            double pz = refWrap((double) (minZ + z * stepZ) * xzScale, halfRoundOff) + oz;
            int zi = refFloor(pz);
            float zf = (float) (pz - zi);
            float sz = refSmooth(zf);
            for (int x = 0; x < sizeX; x++) {
                double px = refWrap((double) (minX + x * stepX) * xzScale, halfRoundOff) + ox;
                int xi = refFloor(px);
                float xf = (float) (px - xi);
                float sx = refSmooth(xf);
                int p0 = perms[xi & 255] & 255;
                int p1 = perms[(xi + 1) & 255] & 255;
                for (int y = 0; y < sizeY; y++) {
                    double py = refWrap((double) (minY + y * stepY) * yScale, halfRoundOff) + oy;
                    int yi = refFloor(py);
                    float yf = (float) (py - yi);
                    float sy = refSmooth(yf);

                    int p00 = perms[(p0 + yi) & 255] & 255;
                    int p01 = perms[(p0 + yi + 1) & 255] & 255;
                    int p10 = perms[(p1 + yi) & 255] & 255;
                    int p11 = perms[(p1 + yi + 1) & 255] & 255;

                    float v000 = refDot(perms[(p00 + zi) & 255] & 15, xf, yf, zf);
                    float v100 = refDot(perms[(p10 + zi) & 255] & 15, xf - 1f, yf, zf);
                    float v010 = refDot(perms[(p01 + zi) & 255] & 15, xf, yf - 1f, zf);
                    float v110 = refDot(perms[(p11 + zi) & 255] & 15, xf - 1f, yf - 1f, zf);
                    float v001 = refDot(perms[(p00 + zi + 1) & 255] & 15, xf, yf, zf - 1f);
                    float v101 = refDot(perms[(p10 + zi + 1) & 255] & 15, xf - 1f, yf, zf - 1f);
                    float v011 = refDot(perms[(p01 + zi + 1) & 255] & 15, xf, yf - 1f, zf - 1f);
                    float v111 = refDot(perms[(p11 + zi + 1) & 255] & 15, xf - 1f, yf - 1f, zf - 1f);

                    float lx00 = refLerp(sx, v000, v100);
                    float lx10 = refLerp(sx, v010, v110);
                    float ly0 = refLerp(sy, lx00, lx10);
                    float lx01 = refLerp(sx, v001, v101);
                    float lx11 = refLerp(sx, v011, v111);
                    float ly1 = refLerp(sy, lx01, lx11);
                    float n = refLerp(sz, ly0, ly1);
                    out[idx++] += amplitude * n;
                }
            }
        }
    }

    private static double refWrap(double v, double halfRoundOff) {
        if (v >= -halfRoundOff && v < halfRoundOff) return v;
        return v - Math.floor(v / 33_554_432.0 + 0.5) * 33_554_432.0;
    }

    private static int refFloor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    private static float refSmooth(float t) {
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private static float refLerp(float d, float a, float b) {
        return a + d * (b - a);
    }

    private static float refDot(int g, float x, float y, float z) {
        return (PerlinNoiseEngine.GRAD_X[g] * x + PerlinNoiseEngine.GRAD_Z[g] * z) + PerlinNoiseEngine.GRAD_Y[g] * y;
    }

    @Test
    void nativeRustAvx2AndJavaFastMatchVanillaZeroUlp() {
        try (NativeBridge bridge = new NativeBridge(HardwareCapabilities.detect())) {
            bridge.initialize(true);
            assertTrue(bridge.isLoaded(), "Expected bundled ferrum_bridge.dll to load: " + bridge.status());
            assertEquals(NativeBridge.EXPECTED_ABI_VERSION, bridge.abiVersion());

            int layers = 8;
            byte[][] perms = new byte[layers][];
            double[] ox = new double[layers];
            double[] oy = new double[layers];
            double[] oz = new double[layers];
            double[] freqs = new double[layers];
            float[] amps = new float[layers];
            Random rng = new Random(20260401L);
            for (int i = 0; i < layers; i++) {
                perms[i] = makePerms(1000L + i);
                ox[i] = rng.nextDouble() * 256.0;
                oy[i] = rng.nextDouble() * 256.0;
                oz[i] = rng.nextDouble() * 256.0;
                freqs[i] = Math.pow(2.0, -7 + i);
                amps[i] = (float) Math.pow(0.5, i);
            }
            PerlinNoiseEngine.PackedPerlinStack stack = new PerlinNoiseEngine.PackedPerlinStack(perms, ox, oy, oz, freqs, amps);

            int[][] volumes = {
                    {-64, -64, 128, 4, 4, 4, 5, 49, 5},
                    {33_554_400, -32, -33_554_400, 4, 8, 4, 5, 25, 5},
                    {0, 0, 0, 1, 1, 1, 16, 17, 16},
                    {-13, 5, 7, 1, 1, 1, 1, 1, 1}
            };

            for (int[] v : volumes) {
                int total = v[6] * v[7] * v[8];
                float[] refOut = new float[total];
                float[] javaOut = new float[total];
                float[] rustOut = new float[total];
                Arrays.fill(refOut, 0.25f);
                Arrays.fill(javaOut, 0.25f);
                Arrays.fill(rustOut, 0.25f);

                for (int i = 0; i < layers; i++) {
                    vanillaReferenceAddToVolume(perms[i], ox[i], oy[i], oz[i], refOut,
                            v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8],
                            0.25 * freqs[i], 0.125 * freqs[i], 0.75f * amps[i]);
                }
                PerlinNoiseEngine.addStackVolumeJavaFast(stack, javaOut,
                        v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8],
                        0.25, 0.125, 0.75f);
                assertTrue(bridge.addPerlinStackVolume(rustOut, layers,
                        stack.permsSeg, stack.offsetsSeg, stack.freqsSeg, stack.ampsSeg,
                        v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8],
                        0.25, 0.125, 0.75f));

                for (int idx = 0; idx < total; idx++) {
                    assertEquals(Float.floatToRawIntBits(refOut[idx]), Float.floatToRawIntBits(javaOut[idx]),
                            "Java fast mismatch at idx=" + idx);
                    assertEquals(Float.floatToRawIntBits(refOut[idx]), Float.floatToRawIntBits(rustOut[idx]),
                            "Rust AVX2 mismatch at idx=" + idx + " ref=" + refOut[idx] + " rust=" + rustOut[idx]);
                }
            }

            // Synthetic comparison: Vanilla Java vs Java Fast vs Rust AVX2 on MC 26.3 5x49x5 x 8-octave noise cell
            int n = 5 * 49 * 5;
            float[] bufRef = new float[n];
            float[] bufJava = new float[n];
            float[] bufRust = new float[n];
            for (int w = 0; w < 300; w++) {
                Arrays.fill(bufRef, 0f);
                for (int i = 0; i < layers; i++) {
                    vanillaReferenceAddToVolume(perms[i], ox[i], oy[i], oz[i], bufRef, -64, -64, 128, 4, 4, 4, 5, 49, 5, 0.25 * freqs[i], 0.125 * freqs[i], amps[i]);
                }
                Arrays.fill(bufJava, 0f);
                PerlinNoiseEngine.addStackVolumeJavaFast(stack, bufJava, -64, -64, 128, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 1f);
                Arrays.fill(bufRust, 0f);
                bridge.addPerlinStackVolume(bufRust, layers, stack.permsSeg, stack.offsetsSeg, stack.freqsSeg, stack.ampsSeg, -64, -64, 128, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 1f);
            }
            int iters = 1500;
            long tRef0 = System.nanoTime();
            for (int k = 0; k < iters; k++) {
                for (int i = 0; i < layers; i++) {
                    vanillaReferenceAddToVolume(perms[i], ox[i], oy[i], oz[i], bufRef, -64, -64, 128, 4, 4, 4, 5, 49, 5, 0.25 * freqs[i], 0.125 * freqs[i], amps[i]);
                }
            }
            double refUs = (System.nanoTime() - tRef0) / (iters * 1000.0);

            long tJava0 = System.nanoTime();
            for (int k = 0; k < iters; k++) {
                PerlinNoiseEngine.addStackVolumeJavaFast(stack, bufJava, -64, -64, 128, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 1f);
            }
            double javaUs = (System.nanoTime() - tJava0) / (iters * 1000.0);

            long tRust0 = System.nanoTime();
            for (int k = 0; k < iters; k++) {
                bridge.addPerlinStackVolume(bufRust, layers, stack.permsSeg, stack.offsetsSeg, stack.freqsSeg, stack.ampsSeg, -64, -64, 128, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 1f);
            }
            double rustUs = (System.nanoTime() - tRust0) / (iters * 1000.0);

            System.out.printf("[PerlinStack 5x49x5x8] Vanilla=%.1f us | JavaFast=%.1f us (%.2fx) | RustAVX2=%.1f us (%.2fx vs vanilla, %.2fx vs javaFast)%n",
                    refUs, javaUs, refUs / javaUs, rustUs, refUs / rustUs, javaUs / rustUs);

            // Verify ABI v3 SmearedPerlinNoise 0-ULP JavaFast vs Rust AVX2 (+ 4-wide tail) parity
            double[] fudges = {0.125, 0.25, 0.5, 1.0};
            for (int[] v : volumes) {
                int total = v[6] * v[7] * v[8];
                for (double fudge : fudges) {
                    float[] jSmeared = new float[total];
                    float[] rSmeared = new float[total];
                    Arrays.fill(jSmeared, -0.375f);
                    Arrays.fill(rSmeared, -0.375f);
                    PerlinNoiseEngine.addSmearedVolumeJavaFast(perms[0], ox[0], oy[0], oz[0], fudge, jSmeared,
                            v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], 0.0625, 0.03125, 0.625f);
                    assertTrue(bridge.addSmearedPerlinVolume(rSmeared, perms[0], ox[0], oy[0], oz[0], fudge,
                            v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], 0.0625, 0.03125, 0.625f));
                    for (int idx = 0; idx < total; idx++) {
                        assertEquals(Float.floatToRawIntBits(jSmeared[idx]), Float.floatToRawIntBits(rSmeared[idx]),
                                "Rust ABI v3 SmearedPerlin mismatch fudge=" + fudge + " idx=" + idx);
                    }
                }
            }
            assertFalse(bridge.addSmearedPerlinVolume(new float[8], perms[0], 0, 0, 0, 0.0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 0.1, 0.1, 1f));
        }
    }

    @Test
    void nativeBridgeFallsBackCleanlyWhenDisabledOrMissing() {
        try (NativeBridge disabled = new NativeBridge(HardwareCapabilities.detect())) {
            disabled.initialize(false);
            assertFalse(disabled.isLoaded());
            assertTrue(disabled.status().contains("Java fallback"));
        }
        try (NativeBridge missing = new NativeBridge(HardwareCapabilities.detect())) {
            missing.initialize(true, "nonexistent_ferrum_lib_xyz");
            assertFalse(missing.isLoaded());
            assertTrue(missing.status().contains("Java fallback"));
        }
        HardwareCapabilities unknownOs = new HardwareCapabilities(
                HardwareCapabilities.OsType.OTHER, HardwareCapabilities.ArchType.OTHER,
                "UnknownOS", "unknown", 4, 1024L * 1024 * 1024, true, 25, "OpenJDK"
        );
        try (NativeBridge unsupported = new NativeBridge(unknownOs)) {
            unsupported.initialize(true);
            assertFalse(unsupported.isLoaded());
            assertTrue(unsupported.status().contains("Java fallback"));
        }
        assertEquals("NEON", NativeBridge.formatFeatures(NativeBridge.FEAT_NEON));
        assertEquals("SCALAR", NativeBridge.formatFeatures(0));
    }

    @Test
    void adaptiveEngineSwitchesWithHysteresisAndRollsBackOnRegression() {
        AdaptiveExecutionEngine engine = new AdaptiveExecutionEngine(true);
        int b = AdaptiveExecutionEngine.BUCKET_LARGE;

        // Warmup: Native clearly faster (500 ns vs 2000 ns)
        for (int i = 0; i < 60; i++) {
            int tok = engine.beginDispatch(b, true);
            if (tok == 2) engine.recordSample(b, AdaptiveExecutionEngine.Strategy.JAVA_FAST, 2000L);
            if (tok == 3) engine.recordSample(b, AdaptiveExecutionEngine.Strategy.NATIVE_SIMD, 500L);
        }
        assertEquals(AdaptiveExecutionEngine.Strategy.NATIVE_SIMD, engine.snapshot(b).active());
        assertEquals(1, engine.snapshot(b).switches());

        // Client render-thread boost guard immediately routes dispatch to untimed JAVA_FAST (0)
        engine.setClientBoostGuard(true);
        assertEquals(0, engine.beginDispatch(b, true));
        assertTrue(engine.summary().contains("boostGuard=ON"));
        engine.setClientBoostGuard(false);
        assertEquals(1, engine.beginDispatch(b, true));

        // Simulate sudden native regression (5000 ns vs 1000 ns) -> must roll back immediately
        for (int i = 0; i < 20; i++) {
            engine.recordSample(b, AdaptiveExecutionEngine.Strategy.NATIVE_SIMD, 5000L);
        }
        assertEquals(AdaptiveExecutionEngine.Strategy.JAVA_FAST, engine.snapshot(b).active());
        assertTrue(engine.snapshot(b).rollbacks() >= 1);
    }

    @Test
    void entropySchedulerRespectsBackpressureCancellationAndShutdown() throws Exception {
        try (EntropyScheduler unused = new EntropyScheduler(HardwareCapabilities.detect(), 2, 8)) {
            assertFalse(unused.isInitialized(), "EntropyScheduler must stay lazy until first submit");
        }
        try (EntropyScheduler sched = new EntropyScheduler(HardwareCapabilities.detect(), 1, 8)) {
            assertFalse(sched.isInitialized());
            CountDownLatch gate = new CountDownLatch(1);
            CompletableFuture<String> blocker = sched.submit(EntropyScheduler.Priority.HIGH, () -> {
                try { gate.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
                return "done";
            });
            assertTrue(sched.isInitialized());
            // Flood past bounded queue depth (8) -> must reject with BackpressureException
            boolean sawBackpressure = false;
            for (int i = 0; i < 20; i++) {
                CompletableFuture<Integer> f = sched.submit(EntropyScheduler.Priority.LOW, () -> 1);
                if (f.isCompletedExceptionally()) {
                    sawBackpressure = true;
                }
            }
            assertTrue(sawBackpressure, "Expected bounded backpressure rejection");
            assertTrue(sched.rejectedCount() > 0);
            gate.countDown();
            assertEquals("done", blocker.get(5, TimeUnit.SECONDS));
        }
    }
}
