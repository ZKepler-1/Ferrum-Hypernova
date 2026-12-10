package dev.ferrum.cache;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CacheAndMathDifferentialTest {

    @Test
    void shapeQueryCacheUsesExactReferenceIdentity() {
        ShapeQueryCache cache = new ShapeQueryCache();
        String a1 = new String("shapeA");
        String a2 = new String("shapeA"); // equal value, different identity!
        Object b = new Object();
        Object op = new Object();

        int idx1 = ShapeQueryCache.slotIndex((byte) 1, a1, b, op);
        assertEquals(-1, cache.probeAt(idx1, (byte) 1, a1, b, op));
        cache.storeAt(idx1, (byte) 1, a1, b, op, true);
        assertEquals(1, cache.probeAt(idx1, (byte) 1, a1, b, op));

        // Different instance must miss even when .equals() would return true
        int idx2 = ShapeQueryCache.slotIndex((byte) 1, a2, b, op);
        assertEquals(-1, cache.probeAt(idx2, (byte) 1, a2, b, op));

        // Different query kind must miss
        int idx3 = ShapeQueryCache.slotIndex((byte) 2, a1, b, op);
        assertEquals(-1, cache.probeAt(idx3, (byte) 2, a1, b, op));

        cache.clear();
        assertEquals(-1, cache.probeAt(idx1, (byte) 1, a1, b, op));
        assertTrue(ShapeQueryCache.estimatedBytesPerThread() <= 16_384);
    }

    @Test
    void biomeQueryCacheInvalidatesByEpochAndClearAll() {
        long mgr1 = BiomeQueryCache.allocateManagerId();
        long mgr2 = BiomeQueryCache.allocateManagerId();
        assertNotEquals(mgr1, mgr2);

        BiomeQueryCache cache = BiomeQueryCache.local();
        long e1 = BiomeQueryCache.currentEpoch();
        int bIdx = BiomeQueryCache.slotIndex(mgr1, 10, 64, -20);
        int qIdx = BiomeQueryCache.slotIndex(mgr1, 2, 16, -5);

        Object plains = new Object();
        Object forest = new Object();
        cache.storeBlock(bIdx, mgr1, e1, 10, 64, -20, plains);
        cache.storeQuart(qIdx, mgr1, e1, 2, 16, -5, forest);

        assertSame(plains, cache.probeBlock(bIdx, mgr1, e1, 10, 64, -20));
        assertSame(forest, cache.probeQuart(qIdx, mgr1, e1, 2, 16, -5));
        assertNull(cache.probeBlock(BiomeQueryCache.slotIndex(mgr2, 10, 64, -20), mgr2, e1, 10, 64, -20));

        BiomeQueryCache.bumpEpoch();
        long e2 = BiomeQueryCache.currentEpoch();
        assertTrue(e2 > e1);
        assertNull(cache.probeBlock(bIdx, mgr1, e2, 10, 64, -20));
        assertNull(cache.probeQuart(qIdx, mgr1, e2, 2, 16, -5));

        cache.storeBlock(bIdx, mgr1, e2, 10, 64, -20, plains);
        BiomeQueryCache.clearAll();
        assertNull(cache.probeBlock(bIdx, mgr1, BiomeQueryCache.currentEpoch(), 10, 64, -20));
        assertTrue(BiomeQueryCache.estimatedBytesPerThread() <= 32_768);
    }

    @Test
    void clientEpochBumpDoesNotInvalidateServerBiomeEntries() {
        long serverMgr = BiomeQueryCache.allocateManagerId();
        long clientMgr = BiomeQueryCache.allocateManagerId();
        BiomeQueryCache cache = BiomeQueryCache.local();

        long srvEpochBefore = BiomeQueryCache.currentEpoch(false);
        long cliEpochBefore = BiomeQueryCache.currentEpoch(true);

        int sIdx = cache.indexFor(serverMgr, 32, 70, -16);
        int sqIdx = cache.indexFor(serverMgr, 8, 17, -4);
        int cIdx = cache.indexFor(clientMgr, 32, 70, -16);

        Object taiga = new Object();
        Object desert = new Object();
        cache.storeBlock(sIdx, serverMgr, srvEpochBefore, 32, 70, -16, taiga);
        cache.storeQuart(sqIdx, serverMgr, srvEpochBefore, 8, 17, -4, taiga);
        cache.storeBlock(cIdx, clientMgr, cliEpochBefore, 32, 70, -16, desert);

        BiomeQueryCache.bumpClientEpoch();
        long srvEpochAfterClientBump = BiomeQueryCache.currentEpoch(false);
        long cliEpochAfterClientBump = BiomeQueryCache.currentEpoch(true);

        assertEquals(srvEpochBefore, srvEpochAfterClientBump);
        assertTrue(cliEpochAfterClientBump > cliEpochBefore);
        assertSame(taiga, cache.probeBlock(sIdx, serverMgr, srvEpochAfterClientBump, 32, 70, -16));
        assertSame(taiga, cache.probeQuart(sqIdx, serverMgr, srvEpochAfterClientBump, 8, 17, -4));
        assertNull(cache.probeBlock(cIdx, clientMgr, cliEpochAfterClientBump, 32, 70, -16));

        // Server bump leaves freshly populated client entries intact
        cache.storeBlock(cIdx, clientMgr, cliEpochAfterClientBump, 32, 70, -16, desert);
        BiomeQueryCache.bumpServerEpoch();
        assertNull(cache.probeBlock(sIdx, serverMgr, BiomeQueryCache.currentEpoch(false), 32, 70, -16));
        assertSame(desert, cache.probeBlock(cIdx, clientMgr, BiomeQueryCache.currentEpoch(true), 32, 70, -16));

        // clearAll() invalidates both sides
        BiomeQueryCache.clearAll();
        assertNull(cache.probeBlock(cIdx, clientMgr, BiomeQueryCache.currentEpoch(true), 32, 70, -16));
    }

    @Test
    void biomeGetFiddleBitExactAcrossSignedLongs() {
        long[] edges = {
                0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE,
                1L << 24, -(1L << 24), (1023L << 24), -(1023L << 24), (1024L << 24), -(1024L << 24),
                0xFFFF_FFFF_FFFF_FFFFL, 0x8000_0000_0100_0000L
        };
        for (long s : edges) {
            assertFiddleBitExact(s);
        }
        Random rng = new Random(20260401L);
        for (int i = 0; i < 100_000; i++) {
            assertFiddleBitExact(rng.nextLong());
        }
    }

    private static void assertFiddleBitExact(long seed) {
        double ref = ((double) Math.floorMod(seed >> 24, 1024) / 1024.0 - 0.5) * 0.9;
        double opt = ((double) ((int) ((seed >> 24) & 1023L)) * (1.0 / 1024.0) - 0.5) * 0.9;
        assertEquals(Double.doubleToRawLongBits(ref), Double.doubleToRawLongBits(opt),
                "Bit mismatch for seed=" + seed);
    }

    @Test
    void climateAxisDistanceMatchesVanillaExact() {
        Random rng = new Random(1337L);
        for (int i = 0; i < 100_000; i++) {
            long a = rng.nextInt(40_000) - 20_000;
            long b = rng.nextInt(40_000) - 20_000;
            long min = Math.min(a, b);
            long max = Math.max(a, b);
            long v = rng.nextInt(60_000) - 30_000;

            long refAbove = v - max;
            long refBelow = min - v;
            long ref = refAbove > 0L ? refAbove : Math.max(refBelow, 0L);

            long above = v - max;
            long opt = above > 0L ? above : Math.max(min - v, 0L);
            assertEquals(ref, opt);
        }
    }

    @Test
    void powerOfTwoBitStorageMathMatchesDivision() {
        int[] pow2Bits = {1, 2, 4, 8, 16, 32};
        for (int bits : pow2Bits) {
            int vpl = 64 / bits;
            int cellShift = Integer.numberOfTrailingZeros(vpl);
            int cellMask = vpl - 1;
            int bitsShift = Integer.numberOfTrailingZeros(bits);
            for (int idx = 0; idx < 4096; idx++) {
                int refCell = idx / vpl;
                int refBit = (idx - refCell * vpl) * bits;
                assertEquals(refCell, idx >>> cellShift);
                assertEquals(refBit, (idx & cellMask) << bitsShift);
            }
        }
    }
}
