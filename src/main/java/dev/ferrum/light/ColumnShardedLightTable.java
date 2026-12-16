package dev.ferrum.light;

import dev.ferrum.memory.FerrumMemoryStats;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntMaps;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Arrays;

/**
 * Single-writer, wait-free multi-reader 256-shard copy-on-write snapshot table for Minecraft's
 * visible lighting sections (and per-column sky-light {@code topSections} bounds).
 *
 * <p>Sharding by chunk column ({@code sectionPos & ~0xFFFFFL}, matching {@code SectionPos.getZeroNode})
 * provides two properties simultaneously:
 * <ol>
 *   <li>All vertical sections in a chunk column coalesce into a single ~384-byte immutable shard copy
 *       on {@link #publishDirty(int)}, eliminating vanilla's full 192+ KiB {@code Long2ObjectOpenHashMap.clone()}
 *       and {@code Long2IntOpenHashMap.clone()} churn on every {@code swapSectionMap()} call.</li>
 *   <li>Each published sky-light {@link Shard} holds both the column's {@code topSectionY} and every
 *       {@code DataLayer} in that column atomically, published with release semantics and read via a single
 *       acquire load — zero locks, zero retries, and zero cross-field tearing.</li>
 * </ol>
 */
public final class ColumnShardedLightTable {
    public static final int SHARD_COUNT = 256;
    private static final int SHARD_MASK = SHARD_COUNT - 1;
    private static final long[] EMPTY_LONGS = new long[0];
    private static final Object[] EMPTY_OBJECTS = new Object[0];
    private static final int[] EMPTY_INTS = new int[0];

    private static final VarHandle SHARDS_VH = MethodHandles.arrayElementVarHandle(Shard[].class);

    public static final class Shard {
        public static final Shard EMPTY = new Shard(
                EMPTY_LONGS, EMPTY_OBJECTS, 0, false, null,
                EMPTY_LONGS, EMPTY_INTS, 0, false, 0
        );

        private final long[] secKeys;
        private final Object[] secVals;
        private final int secMask;
        private final boolean hasZeroSec;
        private final Object zeroSecVal;

        private final long[] topKeys;
        private final int[] topVals;
        private final int topMask;
        private final boolean hasZeroTop;
        private final int zeroTopVal;

        Shard(
                long[] secKeys, Object[] secVals, int secMask, boolean hasZeroSec, Object zeroSecVal,
                long[] topKeys, int[] topVals, int topMask, boolean hasZeroTop, int zeroTopVal
        ) {
            this.secKeys = secKeys;
            this.secVals = secVals;
            this.secMask = secMask;
            this.hasZeroSec = hasZeroSec;
            this.zeroSecVal = zeroSecVal;
            this.topKeys = topKeys;
            this.topVals = topVals;
            this.topMask = topMask;
            this.hasZeroTop = hasZeroTop;
            this.zeroTopVal = zeroTopVal;
        }

        public Object getSection(long sectionPos) {
            if (sectionPos == 0L) {
                return this.hasZeroSec ? this.zeroSecVal : null;
            }
            int mask = this.secMask;
            if (mask == 0) {
                return null;
            }
            long[] keys = this.secKeys;
            int slot = (int) HashCommon.mix(sectionPos) & mask;
            while (true) {
                long k = keys[slot];
                if (k == 0L) {
                    return null;
                }
                if (k == sectionPos) {
                    return this.secVals[slot];
                }
                slot = (slot + 1) & mask;
            }
        }

        public int getTopSection(long columnKey, int defaultLowestY) {
            if (columnKey == 0L) {
                return this.hasZeroTop ? this.zeroTopVal : defaultLowestY;
            }
            int mask = this.topMask;
            if (mask == 0) {
                return defaultLowestY;
            }
            long[] keys = this.topKeys;
            int slot = (int) HashCommon.mix(columnKey) & mask;
            while (true) {
                long k = keys[slot];
                if (k == 0L) {
                    return defaultLowestY;
                }
                if (k == columnKey) {
                    return this.topVals[slot];
                }
                slot = (slot + 1) & mask;
            }
        }
    }

    private final boolean trackTopSections;
    private final Shard[] published = new Shard[SHARD_COUNT];
    private volatile int currentLowestY = Integer.MAX_VALUE;

    // Writer-only shard state (mutated exclusively on the light engine thread during <init> / swapSectionMap)
    private final Long2ObjectOpenHashMap<Object>[] writerSections;
    private final Long2IntOpenHashMap[] writerTops;
    private final long[] dirtyBits = new long[SHARD_COUNT >>> 6];
    private long publishedShardRebuilds = 0L;

    @SuppressWarnings("unchecked")
    public ColumnShardedLightTable(boolean trackTopSections) {
        this.trackTopSections = trackTopSections;
        Arrays.fill(this.published, Shard.EMPTY);
        this.writerSections = new Long2ObjectOpenHashMap[SHARD_COUNT];
        this.writerTops = trackTopSections ? new Long2IntOpenHashMap[SHARD_COUNT] : null;
    }

    /** Matches {@code SectionPos.getZeroNode(long)} ({@code sectionPos & -1048576L}). */
    public static long columnKey(long sectionPos) {
        return sectionPos & ~0xFFFFFL;
    }

    private static int shardIndex(long columnKey) {
        return (int) HashCommon.mix(columnKey) & SHARD_MASK;
    }

    public Shard shardForColumn(long columnKey) {
        return (Shard) SHARDS_VH.getAcquire(this.published, shardIndex(columnKey));
    }

    public Object getSection(long sectionPos) {
        return shardForColumn(columnKey(sectionPos)).getSection(sectionPos);
    }

    public int currentLowestY() {
        return this.currentLowestY;
    }

    public void putOrRemoveSection(long sectionPos, Object value) {
        int s = shardIndex(columnKey(sectionPos));
        Long2ObjectOpenHashMap<Object> map = this.writerSections[s];
        if (value != null) {
            if (map == null) {
                map = new Long2ObjectOpenHashMap<>(32, 0.75f);
                this.writerSections[s] = map;
            }
            Object prev = map.put(sectionPos, value);
            if (prev != value) {
                markDirty(s);
            }
        } else if (map != null) {
            if (map.remove(sectionPos) != null) {
                if (map.isEmpty()) {
                    this.writerSections[s] = null;
                }
                markDirty(s);
            }
        }
    }

    public void putOrRemoveTopSection(long columnKey, boolean present, int topY) {
        if (!this.trackTopSections) {
            return;
        }
        int s = shardIndex(columnKey);
        Long2IntOpenHashMap map = this.writerTops[s];
        if (present) {
            if (map == null) {
                map = new Long2IntOpenHashMap(8, 0.75f);
                this.writerTops[s] = map;
            }
            if (!map.containsKey(columnKey) || map.get(columnKey) != topY) {
                map.put(columnKey, topY);
                markDirty(s);
            }
        } else if (map != null && map.containsKey(columnKey)) {
            map.remove(columnKey);
            if (map.isEmpty()) {
                this.writerTops[s] = null;
            }
            markDirty(s);
        }
    }

    /**
     * Publishes all shards dirtied since the previous call using acquire/release ordering.
     * Writes {@code currentLowestY} before releasing updated shards so readers observing a new
     * shard always observe the matching or lower {@code currentLowestY}.
     */
    public int publishDirty(int lowestY) {
        if (this.currentLowestY != lowestY) {
            this.currentLowestY = lowestY;
        }
        int rebuilt = 0;
        for (int w = 0; w < this.dirtyBits.length; w++) {
            long bits = this.dirtyBits[w];
            if (bits == 0L) {
                continue;
            }
            this.dirtyBits[w] = 0L;
            while (bits != 0L) {
                int bit = Long.numberOfTrailingZeros(bits);
                bits &= bits - 1L;
                int s = (w << 6) | bit;
                Shard snapshot = buildShard(this.writerSections[s], this.trackTopSections ? this.writerTops[s] : null);
                SHARDS_VH.setRelease(this.published, s, snapshot);
                rebuilt++;
            }
        }
        if (rebuilt > 0) {
            this.publishedShardRebuilds += rebuilt;
            FerrumMemoryStats.recordLightShardsPublished(rebuilt);
        }
        return rebuilt;
    }

    public long publishedShardRebuilds() {
        return this.publishedShardRebuilds;
    }

    private void markDirty(int shardIdx) {
        this.dirtyBits[shardIdx >>> 6] |= (1L << (shardIdx & 63));
    }

    private static Shard buildShard(Long2ObjectOpenHashMap<Object> secMap, Long2IntOpenHashMap topMap) {
        boolean secEmpty = secMap == null || secMap.isEmpty();
        boolean topEmpty = topMap == null || topMap.isEmpty();
        if (secEmpty && topEmpty) {
            return Shard.EMPTY;
        }

        long[] secKeys = EMPTY_LONGS;
        Object[] secVals = EMPTY_OBJECTS;
        int secMask = 0;
        boolean hasZeroSec = false;
        Object zeroSecVal = null;
        if (!secEmpty) {
            hasZeroSec = secMap.containsKey(0L);
            if (hasZeroSec) {
                zeroSecVal = secMap.get(0L);
            }
            int nonZero = secMap.size() - (hasZeroSec ? 1 : 0);
            if (nonZero > 0) {
                int cap = Math.max(2, HashCommon.arraySize(nonZero, 0.65f));
                if (cap == nonZero) {
                    cap <<= 1;
                }
                secMask = cap - 1;
                secKeys = new long[cap];
                secVals = new Object[cap];
                for (Long2ObjectMap.Entry<Object> e : Long2ObjectMaps.fastIterable(secMap)) {
                    long k = e.getLongKey();
                    if (k == 0L) {
                        continue;
                    }
                    int slot = (int) HashCommon.mix(k) & secMask;
                    while (secKeys[slot] != 0L) {
                        slot = (slot + 1) & secMask;
                    }
                    secKeys[slot] = k;
                    secVals[slot] = e.getValue();
                }
            }
        }

        long[] topKeys = EMPTY_LONGS;
        int[] topVals = EMPTY_INTS;
        int topMask = 0;
        boolean hasZeroTop = false;
        int zeroTopVal = 0;
        if (!topEmpty) {
            hasZeroTop = topMap.containsKey(0L);
            if (hasZeroTop) {
                zeroTopVal = topMap.get(0L);
            }
            int nonZero = topMap.size() - (hasZeroTop ? 1 : 0);
            if (nonZero > 0) {
                int cap = Math.max(2, HashCommon.arraySize(nonZero, 0.65f));
                if (cap == nonZero) {
                    cap <<= 1;
                }
                topMask = cap - 1;
                topKeys = new long[cap];
                topVals = new int[cap];
                for (Long2IntMap.Entry e : Long2IntMaps.fastIterable(topMap)) {
                    long k = e.getLongKey();
                    if (k == 0L) {
                        continue;
                    }
                    int slot = (int) HashCommon.mix(k) & topMask;
                    while (topKeys[slot] != 0L) {
                        slot = (slot + 1) & topMask;
                    }
                    topKeys[slot] = k;
                    topVals[slot] = e.getIntValue();
                }
            }
        }

        return new Shard(secKeys, secVals, secMask, hasZeroSec, zeroSecVal, topKeys, topVals, topMask, hasZeroTop, zeroTopVal);
    }
}
