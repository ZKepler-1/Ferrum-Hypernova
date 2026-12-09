package dev.ferrum.worldgen;

/**
 * Shared runtime limits for Minecraft's {@code DensityBufferPool}, computed once at startup
 * from {@link dev.ferrum.config.PerformanceProfile} and {@code memory.cacheBudgetMiB}.
 */
public final class DensityPoolBudget {
    public static final int DEFAULT_MAX_BUFFERS = 96;
    public static final int DEFAULT_RETENTION_TICKS = 100;

    private static volatile int maxPooledBuffers = DEFAULT_MAX_BUFFERS;
    private static volatile int retentionTicks = DEFAULT_RETENTION_TICKS;

    private DensityPoolBudget() {}

    public static void configure(int maxBuffers, int maxAgeTicks) {
        maxPooledBuffers = Math.max(16, Math.min(256, maxBuffers));
        retentionTicks = Math.max(20, Math.min(400, maxAgeTicks));
    }

    public static int maxPooledBuffers() {
        return maxPooledBuffers;
    }

    public static int retentionTicks() {
        return retentionTicks;
    }
}
