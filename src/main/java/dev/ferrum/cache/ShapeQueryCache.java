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
    public static final int DEFAULT_TABLE_SIZE = 512;
    public static final int TABLE_SIZE = DEFAULT_TABLE_SIZE;

    private static volatile int configuredTableSize = DEFAULT_TABLE_SIZE;
    private static volatile int configuredMask = DEFAULT_TABLE_SIZE - 1;

    private static final ThreadLocal<ShapeQueryCache> LOCAL = ThreadLocal.withInitial(() -> new ShapeQueryCache(configuredTableSize));

    private final int tableSize;
    private final int mask;
    private final Object[] keyA;
    private final Object[] keyB;
    private final Object[] keyOp;
    private final byte[] kind;
    private final boolean[] result;

    public ShapeQueryCache() {
        this(configuredTableSize);
    }

    public ShapeQueryCache(int size) {
        int clamped = normalizeTableSize(size);
        this.tableSize = clamped;
        this.mask = clamped - 1;
        this.keyA = new Object[clamped];
        this.keyB = new Object[clamped];
        this.keyOp = new Object[clamped];
        this.kind = new byte[clamped];
        this.result = new boolean[clamped];
    }

    public static void configureTableSize(int size) {
        int clamped = normalizeTableSize(size);
        configuredTableSize = clamped;
        configuredMask = clamped - 1;
    }

    public static int configuredTableSize() {
        return configuredTableSize;
    }

    private static int normalizeTableSize(int size) {
        int clamped = Math.max(64, Math.min(4096, size));
        return Integer.highestOneBit(clamped);
    }

    public int tableSize() {
        return this.tableSize;
    }

    public int indexFor(byte queryKind, Object a, Object b, Object op) {
        return hash(queryKind, a, b, op) & this.mask;
    }

    private long hits;
    private long misses;

    public static ShapeQueryCache local() {
        return LOCAL.get();
    }

    public static int slotIndex(byte queryKind, Object a, Object b, Object op) {
        return hash(queryKind, a, b, op) & configuredMask;
    }

    private static int hash(byte queryKind, Object a, Object b, Object op) {
        int h = queryKind * 0x9E3779B9;
        h = (h ^ System.identityHashCode(a)) * 0x85EBCA6B;
        h = (h ^ System.identityHashCode(b)) * 0xC2B2AE35;
        h ^= System.identityHashCode(op);
        return h ^ (h >>> 16);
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
        for (int i = 0; i < this.tableSize; i++) {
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
        return configuredTableSize * (3 * 4 + 1 + 1);
    }
}
