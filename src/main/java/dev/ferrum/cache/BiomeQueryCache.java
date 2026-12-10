package dev.ferrum.cache;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Leak-free, bounded, epoch-invalidated two-tier thread-local cache for BiomeManager queries:
 *  - Tier 1 (block-coord, 512 slots): eliminates repeated 8-corner Voronoi calculations on identical blocks.
 *  - Tier 2 (quart-coord, 512 slots): eliminates redundant noiseBiomeSource chunk/palette lookups across
 *    all 64 blocks sharing a 4x4x4 Voronoi corner — accelerating cold streaming sweeps with 0 extra lookups.
 *
 * Unlike legacy Ferrum, NO strong reference to BiomeManager, Level, or WorldGenRegion is ever retained.
 * Managers are keyed by monotonic 64-bit IDs; clearAll() wipes Holder references on world shutdown.
 */
public final class BiomeQueryCache {
    public static final int DEFAULT_TABLE_SIZE = 512;
    public static final int TABLE_SIZE = DEFAULT_TABLE_SIZE;

    private static volatile int configuredTableSize = DEFAULT_TABLE_SIZE;
    private static volatile int configuredMask = DEFAULT_TABLE_SIZE - 1;

    private static final AtomicLong NEXT_MANAGER_ID = new AtomicLong(1L);
    private static final AtomicLong SERVER_EPOCH = new AtomicLong(1L);
    private static final AtomicLong CLIENT_EPOCH = new AtomicLong(1L);
    private static final CopyOnWriteArrayList<WeakReference<BiomeQueryCache>> INSTANCES = new CopyOnWriteArrayList<>();

    private static final ThreadLocal<BiomeQueryCache> LOCAL = ThreadLocal.withInitial(() -> {
        BiomeQueryCache cache = new BiomeQueryCache(configuredTableSize);
        INSTANCES.add(new WeakReference<>(cache));
        pruneDeadRefs();
        return cache;
    });

    private final int tableSize;
    private final int mask;

    // Tier 1: exact block-coordinate results
    private final long[] blkMgr;
    private final long[] blkEpoch;
    private final int[] blkX;
    private final int[] blkY;
    private final int[] blkZ;
    private final Object[] blkVal;

    // Tier 2: noise-biome quart-coordinate results (4x4x4 block volume per entry)
    private final long[] qMgr;
    private final long[] qEpoch;
    private final int[] qX;
    private final int[] qY;
    private final int[] qZ;
    private final Object[] qVal;

    public BiomeQueryCache() {
        this(configuredTableSize);
    }

    public BiomeQueryCache(int size) {
        int clamped = normalizeTableSize(size);
        this.tableSize = clamped;
        this.mask = clamped - 1;
        this.blkMgr = new long[clamped];
        this.blkEpoch = new long[clamped];
        this.blkX = new int[clamped];
        this.blkY = new int[clamped];
        this.blkZ = new int[clamped];
        this.blkVal = new Object[clamped];
        this.qMgr = new long[clamped];
        this.qEpoch = new long[clamped];
        this.qX = new int[clamped];
        this.qY = new int[clamped];
        this.qZ = new int[clamped];
        this.qVal = new Object[clamped];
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

    public int indexFor(long managerId, int x, int y, int z) {
        return hash(managerId, x, y, z) & this.mask;
    }

    private long blockHits;
    private long blockMisses;
    private long quartHits;
    private long quartMisses;

    public static long allocateManagerId() {
        return NEXT_MANAGER_ID.getAndIncrement();
    }

    public static long currentEpoch() {
        return SERVER_EPOCH.get();
    }

    public static long currentEpoch(boolean clientSide) {
        return clientSide ? CLIENT_EPOCH.get() : SERVER_EPOCH.get();
    }

    public static long currentServerEpoch() {
        return SERVER_EPOCH.get();
    }

    public static long currentClientEpoch() {
        return CLIENT_EPOCH.get();
    }

    public static void bumpEpoch() {
        SERVER_EPOCH.incrementAndGet();
    }

    public static void bumpServerEpoch() {
        SERVER_EPOCH.incrementAndGet();
    }

    public static void bumpClientEpoch() {
        CLIENT_EPOCH.incrementAndGet();
    }

    /**
     * Releases all cached biome references across every live thread (called on server stop / disconnect).
     */
    public static void clearAll() {
        SERVER_EPOCH.incrementAndGet();
        CLIENT_EPOCH.incrementAndGet();
        Iterator<WeakReference<BiomeQueryCache>> it = INSTANCES.iterator();
        while (it.hasNext()) {
            WeakReference<BiomeQueryCache> ref = it.next();
            BiomeQueryCache c = ref.get();
            if (c != null) {
                c.clear();
            } else {
                INSTANCES.remove(ref);
            }
        }
    }

    private static void pruneDeadRefs() {
        if (INSTANCES.size() <= 32) {
            return;
        }
        for (WeakReference<BiomeQueryCache> ref : INSTANCES) {
            if (ref.get() == null) {
                INSTANCES.remove(ref);
            }
        }
    }

    public static BiomeQueryCache local() {
        return LOCAL.get();
    }

    public static int slotIndex(long managerId, int x, int y, int z) {
        return hash(managerId, x, y, z) & configuredMask;
    }

    private static int hash(long managerId, int x, int y, int z) {
        int h = (int) (managerId ^ (managerId >>> 32)) * 0x9E3779B9;
        h = (h ^ x) * 0x85EBCA6B;
        h = (h ^ y) * 0xC2B2AE35;
        h ^= z;
        return h ^ (h >>> 16);
    }

    public Object probeBlock(int idx, long managerId, long epoch, int x, int y, int z) {
        if (blkEpoch[idx] == epoch && blkMgr[idx] == managerId
                && blkX[idx] == x && blkZ[idx] == z && blkY[idx] == y) {
            blockHits++;
            return blkVal[idx];
        }
        blockMisses++;
        return null;
    }

    public void storeBlock(int idx, long managerId, long epoch, int x, int y, int z, Object holder) {
        if (holder == null) {
            return;
        }
        blkMgr[idx] = managerId;
        blkX[idx] = x;
        blkY[idx] = y;
        blkZ[idx] = z;
        blkVal[idx] = holder;
        blkEpoch[idx] = epoch;
    }

    public Object probeQuart(int idx, long managerId, long epoch, int qx, int qy, int qz) {
        if (qEpoch[idx] == epoch && qMgr[idx] == managerId
                && qX[idx] == qx && qZ[idx] == qz && qY[idx] == qy) {
            quartHits++;
            return qVal[idx];
        }
        quartMisses++;
        return null;
    }

    public void storeQuart(int idx, long managerId, long epoch, int qx, int qy, int qz, Object holder) {
        if (holder == null) {
            return;
        }
        qMgr[idx] = managerId;
        qX[idx] = qx;
        qY[idx] = qy;
        qZ[idx] = qz;
        qVal[idx] = holder;
        qEpoch[idx] = epoch;
    }

    public void clear() {
        for (int i = 0; i < this.tableSize; i++) {
            blkEpoch[i] = 0L;
            blkVal[i] = null;
            qEpoch[i] = 0L;
            qVal[i] = null;
        }
    }

    public long blockHits() { return blockHits; }
    public long blockMisses() { return blockMisses; }
    public long quartHits() { return quartHits; }
    public long quartMisses() { return quartMisses; }

    public static int estimatedBytesPerThread() {
        // 2 tables * configuredTableSize slots * (8+8+4+4+4+4 bytes)
        return 2 * configuredTableSize * 32;
    }
}
