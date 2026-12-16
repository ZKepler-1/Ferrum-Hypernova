package dev.ferrum.memory;

import java.util.concurrent.atomic.LongAdder;

/**
 * Contention-free session counters tracking avoided heap allocations and copies
 * (PalettedContainer Copy-on-Write snapshots, wait-free light shard publications, etc.).
 * Read only on UI/diagnostic snapshots — zero lock contention on hot paths.
 */
public final class FerrumMemoryStats {
    private static final LongAdder COW_SHARES = new LongAdder();
    private static final LongAdder COW_DETACHES = new LongAdder();
    private static final LongAdder COW_BYTES_SAVED = new LongAdder();
    private static final LongAdder LIGHT_SHARDS_PUBLISHED = new LongAdder();

    private FerrumMemoryStats() {}

    public static void recordCowShare(long estimatedBytesSaved) {
        COW_SHARES.increment();
        if (estimatedBytesSaved > 0L) {
            COW_BYTES_SAVED.add(estimatedBytesSaved);
        }
    }

    public static void recordCowDetach() {
        COW_DETACHES.increment();
    }

    public static void recordLightShardsPublished(long count) {
        if (count > 0L) {
            LIGHT_SHARDS_PUBLISHED.add(count);
        }
    }

    public static long cowShares() {
        return COW_SHARES.sum();
    }

    public static long cowDetaches() {
        return COW_DETACHES.sum();
    }

    public static long cowBytesSaved() {
        return COW_BYTES_SAVED.sum();
    }

    public static long lightShardsPublished() {
        return LIGHT_SHARDS_PUBLISHED.sum();
    }

    public static void reset() {
        COW_SHARES.reset();
        COW_DETACHES.reset();
        COW_BYTES_SAVED.reset();
        LIGHT_SHARDS_PUBLISHED.reset();
    }
}
