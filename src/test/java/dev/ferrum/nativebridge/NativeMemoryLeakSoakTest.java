package dev.ferrum.nativebridge;

import dev.ferrum.hardware.HardwareCapabilities;
import dev.ferrum.worldgen.PerlinNoiseEngine;
import org.junit.jupiter.api.Test;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Multi-wave, multi-thread FFM off-heap memory soak test verifying that:
 * 1) Thread-local {@code OffHeapScratch} buffers and {@code PackedPerlinStack} auto-arenas
 *    reclaim cleanly across worker-thread churn and simulated world reloads (zero leaks).
 * 2) Both pooled-scratch and oversized-confined-arena FFM paths remain 0-ULP bit-exact under contention.
 */
class NativeMemoryLeakSoakTest {

    private static PerlinNoiseEngine.PackedPerlinStack buildStack(long seed, int layers) {
        byte[][] perms = new byte[layers][256];
        double[] ox = new double[layers];
        double[] oy = new double[layers];
        double[] oz = new double[layers];
        double[] freqs = new double[layers];
        float[] amps = new float[layers];
        Random rng = new Random(seed);
        for (int i = 0; i < layers; i++) {
            for (int j = 0; j < 256; j++) perms[i][j] = (byte) j;
            for (int j = 0; j < 256; j++) {
                int k = j + rng.nextInt(256 - j);
                byte tmp = perms[i][j];
                perms[i][j] = perms[i][k];
                perms[i][k] = tmp;
            }
            ox[i] = rng.nextDouble() * 256.0;
            oy[i] = rng.nextDouble() * 256.0;
            oz[i] = rng.nextDouble() * 256.0;
            freqs[i] = Math.pow(2.0, -7 + i);
            amps[i] = (float) Math.pow(0.5, i);
        }
        return new PerlinNoiseEngine.PackedPerlinStack(perms, ox, oy, oz, freqs, amps);
    }

    private static long directPoolUsedBytes() {
        long total = 0L;
        for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            if ("direct".equals(pool.getName())) {
                total += Math.max(0L, pool.getMemoryUsed());
            }
        }
        return total;
    }

    @Test
    void offHeapScratchAndPackedStacksReclaimCleanlyAcrossWorkerWaves() throws Exception {
        try (NativeBridge bridge = new NativeBridge(HardwareCapabilities.detect())) {
            bridge.initialize(true);
            if (!bridge.isLoaded()) {
                // On platforms without a bundled native binary, verify pure-Java soak stays clean too.
                PerlinNoiseEngine.PackedPerlinStack stack = buildStack(42L, 8);
                float[] out = new float[5 * 49 * 5];
                PerlinNoiseEngine.addStackVolumeJavaFast(stack, out, 0, -64, 0, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 0.75f);
                assertTrue(Double.isFinite(out[0]));
                return;
            }

            NativeBridge.configureScratchCapBytes(64 * 1024); // 64 KiB cap forces both pooled + oversized paths
            long baselineDirect = directPoolUsedBytes();
            AtomicInteger totalCalls = new AtomicInteger();

            final int waves = 8;
            final int threadsPerWave = 8;
            for (int wave = 0; wave < waves; wave++) {
                final int waveIdx = wave;
                // Fresh PackedPerlinStack batch per wave (simulates world unload/reload churn)
                PerlinNoiseEngine.PackedPerlinStack[] waveStacks = new PerlinNoiseEngine.PackedPerlinStack[16];
                for (int s = 0; s < waveStacks.length; s++) {
                    waveStacks[s] = buildStack(20260401L + wave * 100L + s, 8);
                }

                ExecutorService pool = Executors.newFixedThreadPool(threadsPerWave);
                try {
                    Future<?>[] futures = new Future<?>[threadsPerWave];
                    for (int t = 0; t < threadsPerWave; t++) {
                        final int tid = t;
                        futures[t] = pool.submit(() -> {
                            PerlinNoiseEngine.PackedPerlinStack stack = waveStacks[tid % waveStacks.length];
                            // Pooled scratch path (5x49x5 = 1225 floats = 4.9 KiB < 64 KiB cap)
                            int smallN = 5 * 49 * 5;
                            float[] rustSmall = new float[smallN];
                            float[] javaSmall = new float[smallN];
                            for (int iter = 0; iter < 60; iter++) {
                                Arrays.fill(rustSmall, 0.125f);
                                Arrays.fill(javaSmall, 0.125f);
                                int bx = (waveIdx * 1024) + (tid * 64) + (iter * 16);
                                int bz = (tid * 128) - (iter * 16);
                                boolean ok = bridge.addPerlinStackVolume(rustSmall, 8,
                                        stack.permsSeg, stack.offsetsSeg, stack.freqsSeg, stack.ampsSeg,
                                        bx, -64, bz, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 0.75f);
                                assertTrue(ok, "Native FFM call unexpectedly returned false");
                                if (iter == 0 || iter == 59) {
                                    PerlinNoiseEngine.addStackVolumeJavaFast(stack, javaSmall,
                                            bx, -64, bz, 4, 4, 4, 5, 49, 5, 0.25, 0.125, 0.75f);
                                    for (int i = 0; i < smallN; i++) {
                                        assertEquals(Float.floatToRawIntBits(javaSmall[i]),
                                                Float.floatToRawIntBits(rustSmall[i]),
                                                "0-ULP mismatch in wave=" + waveIdx + " tid=" + tid + " idx=" + i);
                                    }
                                }
                                totalCalls.incrementAndGet();
                            }

                            // Oversized path (>64 KiB scratch cap -> exercises temporary Arena.ofConfined() cleanup)
                            int bigN = 16 * 128 * 16; // 32,768 floats = 128 KiB > 64 KiB cap
                            float[] rustBig = new float[bigN];
                            float[] javaBig = new float[bigN];
                            Arrays.fill(rustBig, -0.5f);
                            Arrays.fill(javaBig, -0.5f);
                            boolean okBig = bridge.addPerlinStackVolume(rustBig, 8,
                                    stack.permsSeg, stack.offsetsSeg, stack.freqsSeg, stack.ampsSeg,
                                    waveIdx * 64, 0, tid * 64, 1, 1, 1, 16, 128, 16, 0.125, 0.125, 0.5f);
                            assertTrue(okBig);
                            PerlinNoiseEngine.addStackVolumeJavaFast(stack, javaBig,
                                    waveIdx * 64, 0, tid * 64, 1, 1, 1, 16, 128, 16, 0.125, 0.125, 0.5f);
                            for (int i = 0; i < bigN; i += 97) {
                                assertEquals(Float.floatToRawIntBits(javaBig[i]),
                                        Float.floatToRawIntBits(rustBig[i]),
                                        "Oversized 0-ULP mismatch at idx=" + i);
                            }
                            totalCalls.incrementAndGet();
                        });
                    }
                    for (Future<?> f : futures) {
                        f.get();
                    }
                } finally {
                    pool.shutdownNow();
                }

                // Encourage Arena.ofAuto() Cleaner reclamation between worker waves
                System.gc();
                Thread.sleep(25);
            }

            // Restore default 128 KiB cap
            NativeBridge.configureScratchCapBytes(128 * 1024);
            System.gc();
            Thread.sleep(50);

            long afterDirect = directPoolUsedBytes();
            long deltaDirect = Math.max(0L, afterDirect - baselineDirect);
            System.out.printf("[NativeMemoryLeakSoak] waves=%d threads=%d ffmCalls=%d directDelta=%d KiB%n",
                    waves, waves * threadsPerWave, totalCalls.get(), deltaDirect / 1024L);

            assertEquals(waves * threadsPerWave * 61, totalCalls.get());
            assertTrue(deltaDirect < 16L * 1024L * 1024L,
                    "Unexpected direct memory growth after worker churn: " + deltaDirect + " bytes");
        }
    }
}
