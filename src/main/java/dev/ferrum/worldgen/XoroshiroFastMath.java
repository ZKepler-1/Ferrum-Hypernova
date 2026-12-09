package dev.ferrum.worldgen;

import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Xoroshiro128PlusPlus;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * Bit-exact, zero-allocation helpers for {@link XoroshiroRandomSource} positional draws.
 * Matches {@link Xoroshiro128PlusPlus} and {@link XoroshiroRandomSource} output to 0 ULP,
 * including the all-zero seed golden-ratio fallback.
 */
public final class XoroshiroFastMath {
    private static final long ZERO_FALLBACK_LO = -7046029254386353131L;
    private static final long ZERO_FALLBACK_HI = 7640891576956012809L;
    private static final float FLOAT_UNIT = 5.9604645E-8f; // 0x1.0p-24f
    private static final double DOUBLE_UNIT = 1.1102230246251565E-16d; // 0x1.0p-53d

    private XoroshiroFastMath() {}

    @SuppressWarnings("deprecation") // Vanilla XoroshiroPositionalRandomFactory.at(int,int,int) uses Mth.getSeed
    public static long firstNextLong(long factorySeedLo, long factorySeedHi, int x, int y, int z) {
        long lo = Mth.getSeed(x, y, z) ^ factorySeedLo;
        long hi = factorySeedHi;
        if ((lo | hi) == 0L) {
            lo = ZERO_FALLBACK_LO;
            hi = ZERO_FALLBACK_HI;
        }
        return Long.rotateLeft(lo + hi, 17) + lo;
    }

    public static float firstNextFloat(long factorySeedLo, long factorySeedHi, int x, int y, int z) {
        return (firstNextLong(factorySeedLo, factorySeedHi, x, y, z) >>> 40) * FLOAT_UNIT;
    }

    public static double firstNextDouble(long factorySeedLo, long factorySeedHi, int x, int y, int z) {
        return (firstNextLong(factorySeedLo, factorySeedHi, x, y, z) >>> 11) * DOUBLE_UNIT;
    }

    /**
     * Re-seeds an existing single-threaded {@link XoroshiroRandomSource} in place without allocating
     * a new {@link XoroshiroRandomSource} or {@link Xoroshiro128PlusPlus}. Callers must not invoke
     * {@code nextGaussian()} on the re-seeded scratch instance without resetting Gaussian state.
     */
    @SuppressWarnings("deprecation") // Vanilla XoroshiroPositionalRandomFactory.at(int,int,int) uses Mth.getSeed
    public static void reseedPositional(XoroshiroRandomSource rng, long factorySeedLo, long factorySeedHi, int x, int y, int z) {
        long lo = Mth.getSeed(x, y, z) ^ factorySeedLo;
        long hi = factorySeedHi;
        if ((lo | hi) == 0L) {
            lo = ZERO_FALLBACK_LO;
            hi = ZERO_FALLBACK_HI;
        }
        Xoroshiro128PlusPlus core = rng.randomNumberGenerator;
        core.seedLo = lo;
        core.seedHi = hi;
    }
}
