package dev.ferrum.worldgen;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Scoped, bounded, leak-free thread-local pool for {@link DensityBuffer} instances allocated by
 * {@code MaterialRuleContext#getDensitiesInChunk} and {@code MaterialRuleContext#getMinSurfaceLevel}
 * (~7.8% of all steady-state flight allocations in MC 26.3).
 *
 * <p>Buffers are borrowed strictly inside an active {@link #enterScope()} / {@link #exitScope()} pair
 * (guarded by {@code try/finally} in {@code MaterialSystem#buildSurface} and {@code #topMaterial}).
 * Any call made outside an active scope falls back directly to {@link DensityBuffer#createUnpooled(int)}.
 * Borrowed buffers are zero-filled before reuse for exact parity with fresh heap allocations, and
 * all retained per-thread buffers are released on {@link #clearAll()} when a server stops.
 */
public final class MaterialDensityBufferPool {
    private static final int MAX_POOLED_FLOATS = 262_144; // 1 MiB ceiling per single retained buffer
    private static volatile int maxRetainedPerThread = 6;

    private static final CopyOnWriteArrayList<WeakReference<ThreadPool>> POOLS = new CopyOnWriteArrayList<>();
    private static final ThreadLocal<ThreadPool> LOCAL = ThreadLocal.withInitial(() -> {
        ThreadPool pool = new ThreadPool();
        POOLS.add(new WeakReference<>(pool));
        pruneDead();
        return pool;
    });

    private static final class ThreadPool {
        int depth = 0;
        int[] scopeMarks = new int[8];
        DensityBuffer[] inUse = new DensityBuffer[16];
        int inUseCount = 0;
        DensityBuffer[] free = new DensityBuffer[12];
        int freeCount = 0;

        synchronized void clearFree() {
            Arrays.fill(this.free, 0, this.freeCount, null);
            this.freeCount = 0;
        }
    }

    private MaterialDensityBufferPool() {}

    public static void configureFromBudgetMiB(int budgetMiB) {
        if (budgetMiB <= 2) {
            maxRetainedPerThread = 2;
        } else if (budgetMiB >= 16) {
            maxRetainedPerThread = 10;
        } else {
            maxRetainedPerThread = 6;
        }
    }

    public static int maxRetainedPerThread() {
        return maxRetainedPerThread;
    }

    public static void enterScope() {
        ThreadPool pool = LOCAL.get();
        int d = pool.depth;
        if (d == pool.scopeMarks.length) {
            pool.scopeMarks = Arrays.copyOf(pool.scopeMarks, d << 1);
        }
        pool.scopeMarks[d] = pool.inUseCount;
        pool.depth = d + 1;
    }

    public static DensityBuffer borrowIfScoped(int exactSize) {
        if (exactSize <= 0 || exactSize > MAX_POOLED_FLOATS) {
            return DensityBuffer.createUnpooled(exactSize);
        }
        ThreadPool pool = LOCAL.get();
        if (pool.depth <= 0) {
            return DensityBuffer.createUnpooled(exactSize);
        }
        DensityBuffer reused = null;
        synchronized (pool) {
            int n = pool.freeCount;
            DensityBuffer[] free = pool.free;
            for (int i = n - 1; i >= 0; i--) {
                DensityBuffer candidate = free[i];
                if (candidate != null && candidate.size() == exactSize && candidate.capacity() == exactSize) {
                    int last = n - 1;
                    free[i] = free[last];
                    free[last] = null;
                    pool.freeCount = last;
                    reused = candidate;
                    break;
                }
            }
        }
        if (reused != null) {
            Arrays.fill(reused.values, 0, exactSize, 0.0f);
        } else {
            reused = DensityBuffer.createUnpooled(exactSize);
        }
        int u = pool.inUseCount;
        if (u == pool.inUse.length) {
            pool.inUse = Arrays.copyOf(pool.inUse, u << 1);
        }
        pool.inUse[u] = reused;
        pool.inUseCount = u + 1;
        return reused;
    }

    public static void exitScope() {
        ThreadPool pool = LOCAL.get();
        if (pool.depth <= 0) {
            return;
        }
        int mark = pool.scopeMarks[--pool.depth];
        int count = pool.inUseCount;
        if (count <= mark) {
            return;
        }
        int cap = maxRetainedPerThread;
        synchronized (pool) {
            DensityBuffer[] free = pool.free;
            if (free.length < cap) {
                free = Arrays.copyOf(free, cap);
                pool.free = free;
            }
            DensityBuffer[] inUse = pool.inUse;
            for (int i = count - 1; i >= mark; i--) {
                DensityBuffer buf = inUse[i];
                inUse[i] = null;
                if (buf != null && pool.freeCount < cap) {
                    free[pool.freeCount++] = buf;
                }
            }
        }
        pool.inUseCount = mark;
    }

    public static void clearAll() {
        for (WeakReference<ThreadPool> ref : POOLS) {
            ThreadPool p = ref.get();
            if (p != null) {
                p.clearFree();
            } else {
                POOLS.remove(ref);
            }
        }
    }

    private static void pruneDead() {
        if (POOLS.size() <= 32) {
            return;
        }
        for (WeakReference<ThreadPool> ref : POOLS) {
            if (ref.get() == null) {
                POOLS.remove(ref);
            }
        }
    }
}
