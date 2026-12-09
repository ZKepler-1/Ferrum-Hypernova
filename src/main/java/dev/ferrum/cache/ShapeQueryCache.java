package dev.ferrum.cache;

/**
 * Single-probe, bounded, lock-free thread-local cache for pure deterministic VoxelShape
 * queries (blockOccludes, faceShapeOccludes, joinIsNotEmpty, mergedFaceOccludes).
 *
 * Uses exact reference identity (==) on immutable VoxelShape/Direction/BooleanOp objects
 * and returns a precomputed slot index so miss + store computes identity hashes ONCE.
 * Memory budget: 512 slots * ~14 B = ~7 KiB per active thread (compressed oops).
 */
public final class ShapeQueryCache {
    public static final int TABLE_SIZE = 512;
    private static final int MASK = TABLE_SIZE - 1;

    private static final ThreadLocal<ShapeQueryCache> LOCAL = ThreadLocal.withInitial(ShapeQueryCache::new);

    private final Object[] keyA = new Object[TABLE_SIZE];
    private final Object[] keyB = new Object[TABLE_SIZE];
    private final Object[] keyOp = new Object[TABLE_SIZE];
    private final byte[] kind = new byte[TABLE_SIZE];
    private final boolean[] result = new boolean[TABLE_SIZE];

    private long hits;
    private long misses;

    public static ShapeQueryCache local() {
        return LOCAL.get();
    }

    public static int slotIndex(byte queryKind, Object a, Object b, Object op) {
        int h = queryKind * 0x9E3779B9;
        h = (h ^ System.identityHashCode(a)) * 0x85EBCA6B;
        h = (h ^ System.identityHashCode(b)) * 0xC2B2AE35;
        h ^= System.identityHashCode(op);
        return (h ^ (h >>> 16)) & MASK;
    }

    /**
     * Returns 1 for cached true, 0 for cached false, or -1 on cache miss.
     */
    public int probeAt(int idx, byte queryKind, Object a, Object b, Object op) {
        if (kind[idx] == queryKind && keyA[idx] == a && keyB[idx] == b && keyOp[idx] == op) {
            hits++;
            return result[idx] ? 1 : 0;
        }
        misses++;
        return -1;
    }

    public void storeAt(int idx, byte queryKind, Object a, Object b, Object op, boolean value) {
        kind[idx] = queryKind;
        keyA[idx] = a;
        keyB[idx] = b;
        keyOp[idx] = op;
        result[idx] = value;
    }

    public void clear() {
        for (int i = 0; i < TABLE_SIZE; i++) {
            kind[i] = 0;
            keyA[i] = null;
            keyB[i] = null;
            keyOp[i] = null;
        }
    }

    public long hits() { return hits; }
    public long misses() { return misses; }

    public double hitRate() {
        long total = hits + misses;
        return total == 0L ? 0.0 : (double) hits / total;
    }

    public static int estimatedBytesPerThread() {
        return TABLE_SIZE * (3 * 4 + 1 + 1);
    }
}
