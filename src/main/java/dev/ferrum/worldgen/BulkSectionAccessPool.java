package dev.ferrum.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Bounded per-thread pool of {@link Long2ObjectOpenHashMap} instances for short-lived
 * {@code BulkSectionAccess} scopes (~174 MiB / 30s in 7-mod JFR during ore/cave decoration).
 */
public final class BulkSectionAccessPool {
    private static final int MAX_RETAINED_PER_THREAD = 3;
    private static final int MAX_RETAINED_MAP_ENTRIES = 64;

    private static final class ThreadPool {
        @SuppressWarnings("unchecked")
        final Long2ObjectOpenHashMap<LevelChunkSection>[] free = new Long2ObjectOpenHashMap[MAX_RETAINED_PER_THREAD];
        int count = 0;
    }

    private static final ThreadLocal<ThreadPool> LOCAL = ThreadLocal.withInitial(ThreadPool::new);

    private BulkSectionAccessPool() {}

    public static Long2ObjectOpenHashMap<LevelChunkSection> borrow() {
        ThreadPool pool = LOCAL.get();
        int n = pool.count;
        if (n > 0) {
            Long2ObjectOpenHashMap<LevelChunkSection> map = pool.free[--n];
            pool.free[n] = null;
            pool.count = n;
            return map;
        }
        return new Long2ObjectOpenHashMap<>(16);
    }

    public static void release(Long2ObjectOpenHashMap<LevelChunkSection> map) {
        if (map == null) {
            return;
        }
        int sz = map.size();
        map.clear();
        if (sz > MAX_RETAINED_MAP_ENTRIES) {
            return;
        }
        ThreadPool pool = LOCAL.get();
        int n = pool.count;
        if (n < MAX_RETAINED_PER_THREAD) {
            pool.free[n] = map;
            pool.count = n + 1;
        }
    }
}
