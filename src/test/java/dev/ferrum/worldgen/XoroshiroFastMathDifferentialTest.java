package dev.ferrum.worldgen;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.junit.jupiter.api.Test;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class XoroshiroFastMathDifferentialTest {
    @Test
    void firstFloatAndDoubleMatchVanillaBitExact() {
        SplittableRandom gen = new SplittableRandom(0xF344_0001_2026L);
        for (int s = 0; s < 5; s++) {
            long seedLo = gen.nextLong();
            long seedHi = gen.nextLong();
            var factory = new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(seedLo, seedHi);
            for (int i = 0; i < 2_000; i++) {
                int x = (i == 0) ? 0 : (i == 1) ? Integer.MIN_VALUE : (i == 2) ? Integer.MAX_VALUE : gen.nextInt(-500_000, 500_000);
                int y = gen.nextInt(-64, 320);
                int z = gen.nextInt(-500_000, 500_000);
                float expectedF = factory.at(x, y, z).nextFloat();
                float actualF = XoroshiroFastMath.firstNextFloat(seedLo, seedHi, x, y, z);
                assertEquals(Float.floatToRawIntBits(expectedF), Float.floatToRawIntBits(actualF),
                    "firstNextFloat bit mismatch at (" + x + "," + y + "," + z + ")");

                double expectedD = factory.at(x, y, z).nextDouble();
                double actualD = XoroshiroFastMath.firstNextDouble(seedLo, seedHi, x, y, z);
                assertEquals(Double.doubleToRawLongBits(expectedD), Double.doubleToRawLongBits(actualD),
                    "firstNextDouble bit mismatch at (" + x + "," + y + "," + z + ")");
            }
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void zeroSeedFallbackMatchesVanillaBitExact() {
        int x = 1337, y = -42, z = -9001;
        long collidingLo = Mth.getSeed(x, y, z);
        long zeroHi = 0L;
        var factory = new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(collidingLo, zeroHi);

        assertEquals(
            Float.floatToRawIntBits(factory.at(x, y, z).nextFloat()),
            Float.floatToRawIntBits(XoroshiroFastMath.firstNextFloat(collidingLo, zeroHi, x, y, z))
        );
        assertEquals(
            Double.doubleToRawLongBits(factory.at(x, y, z).nextDouble()),
            Double.doubleToRawLongBits(XoroshiroFastMath.firstNextDouble(collidingLo, zeroHi, x, y, z))
        );

        RandomSource expected = factory.at(x, y, z);
        XoroshiroRandomSource scratch = new XoroshiroRandomSource(1L, 1L);
        XoroshiroFastMath.reseedPositional(scratch, collidingLo, zeroHi, x, y, z);
        for (int k = 0; k < 16; k++) {
            assertEquals(expected.nextLong(), scratch.nextLong(), "zero-seed stream diverged at step " + k);
        }
    }

    @Test
    void reseedPositionalMatchesAquiferIntTriplesBitExact() {
        SplittableRandom gen = new SplittableRandom(0xA001_F344L);
        long seedLo = gen.nextLong();
        long seedHi = gen.nextLong();
        var factory = new XoroshiroRandomSource.XoroshiroPositionalRandomFactory(seedLo, seedHi);
        XoroshiroRandomSource scratch = new XoroshiroRandomSource(99L, 77L);

        for (int i = 0; i < 10_000; i++) {
            int gx = gen.nextInt(-10_000, 10_000);
            int gy = gen.nextInt(-100, 100);
            int gz = gen.nextInt(-10_000, 10_000);
            RandomSource expected = factory.at(gx, gy, gz);
            XoroshiroFastMath.reseedPositional(scratch, seedLo, seedHi, gx, gy, gz);
            assertEquals(expected.nextInt(10), scratch.nextInt(10));
            assertEquals(expected.nextInt(9), scratch.nextInt(9));
            assertEquals(expected.nextInt(10), scratch.nextInt(10));
        }
    }
}
