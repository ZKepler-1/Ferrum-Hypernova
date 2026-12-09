package dev.ferrum.worldgen;

import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.SmearedPerlinNoise;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SuppressWarnings("deprecation") // Differential test against vanilla MC 26.3 SmearedPerlinNoise
final class SmearedPerlinDifferentialTest {
    @Test
    void smearedVolumeAndPointMatchVanillaZeroUlp() {
        double[] fudgeScales = {0.125, 0.25, 0.5, 1.0, 4.0};
        int[][] volumes = {
                {-512, -64, -384, 4, 8, 4, 5, 49, 5},
                {0, 0, 0, 1, 1, 1, 7, 13, 5},
                {-17, 1, 29, 3, 2, 5, 1, 1, 1},
                {16_777_200, -16_777_210, 16_777_212, 4, 4, 4, 3, 9, 3}
        };
        for (int s = 0; s < fudgeScales.length; s++) {
            double fudge = fudgeScales[s];
            SmearedPerlinNoise vanilla = new SmearedPerlinNoise(new XoroshiroRandomSource(1000L + s, 2000L + s), fudge);
            for (int[] v : volumes) {
                DensityVolume dv = new DensityVolume(v[6], v[7], v[8], v[0], v[1], v[2], v[3], v[4], v[5]);
                DensityBuffer refBuf = DensityBuffer.createUnpooled(dv.size());
                float[] fastOut = new float[dv.size()];
                Arrays.fill(refBuf.values, 0.25f);
                Arrays.fill(fastOut, 0.25f);

                double xzScale = 0.015625 * (1 + s);
                double yScale = 0.03125 * (1 + s);
                float amp = 0.75f / (1 + s);

                vanilla.addToVolume(refBuf, dv, xzScale, yScale, amp);
                PerlinNoiseEngine.addSmearedVolumeJavaFast(
                        vanilla.perms, vanilla.offsetX, vanilla.offsetY, vanilla.offsetZ, fudge,
                        fastOut, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8],
                        xzScale, yScale, amp
                );
                for (int i = 0; i < dv.size(); i++) {
                    assertEquals(
                            Float.floatToRawIntBits(refBuf.values[i]),
                            Float.floatToRawIntBits(fastOut[i]),
                            "Smeared volume bit mismatch at fudge=" + fudge + " idx=" + i
                    );
                }
            }

            SplittableRandom rng = new SplittableRandom(42L + s);
            for (int i = 0; i < 2_000; i++) {
                double x = rng.nextDouble(-10_000.0, 10_000.0);
                double y = (i < 200) ? rng.nextDouble(0.0, 2.0) : rng.nextDouble(-500.0, 500.0);
                double z = rng.nextDouble(-10_000.0, 10_000.0);
                float expected = vanilla.get(x, y, z);
                float actual = PerlinNoiseEngine.sampleSmearedPointFast(
                        vanilla.perms, vanilla.offsetX, vanilla.offsetY, vanilla.offsetZ, fudge, x, y, z);
                assertEquals(Float.floatToRawIntBits(expected), Float.floatToRawIntBits(actual),
                        "Smeared point bit mismatch at fudge=" + fudge + " (" + x + "," + y + "," + z + ")");
            }
        }

        // Quick isolated microbenchmark (5x49x5)
        SmearedPerlinNoise bench = new SmearedPerlinNoise(new XoroshiroRandomSource(1234L, 5678L), 0.25);
        DensityVolume dv = new DensityVolume(5, 49, 5, -512, -64, -384, 4, 8, 4);
        DensityBuffer refBuf = DensityBuffer.createUnpooled(dv.size());
        float[] fastOut = new float[dv.size()];
        for (int i = 0; i < 2_000; i++) {
            bench.addToVolume(refBuf, dv, 0.015625, 0.03125, 0.5f);
            PerlinNoiseEngine.addSmearedVolumeJavaFast(
                    bench.perms, bench.offsetX, bench.offsetY, bench.offsetZ, 0.25,
                    fastOut, -512, -64, -384, 4, 8, 4, 5, 49, 5, 0.015625, 0.03125, 0.5f);
        }
        int iters = 5_000;
        long t0 = System.nanoTime();
        for (int i = 0; i < iters; i++) {
            bench.addToVolume(refBuf, dv, 0.015625, 0.03125, 0.5f);
        }
        double vanUs = (System.nanoTime() - t0) / (1000.0 * iters);
        t0 = System.nanoTime();
        for (int i = 0; i < iters; i++) {
            PerlinNoiseEngine.addSmearedVolumeJavaFast(
                    bench.perms, bench.offsetX, bench.offsetY, bench.offsetZ, 0.25,
                    fastOut, -512, -64, -384, 4, 8, 4, 5, 49, 5, 0.015625, 0.03125, 0.5f);
        }
        double fastUs = (System.nanoTime() - t0) / (1000.0 * iters);
        System.out.printf(Locale.ROOT, "[SmearedPerlin 5x49x5] Vanilla=%.2f us | JavaFast=%.2f us (%.2fx)%n",
                vanUs, fastUs, vanUs / fastUs);
    }
}
