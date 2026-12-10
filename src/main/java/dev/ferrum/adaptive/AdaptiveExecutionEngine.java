package dev.ferrum.adaptive;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * Contention-free runtime execution strategy selector with warmup exploration,
 * EMA cost tracking, hysteresis margins, switching cooldowns, and automatic regression rollback.
 *
 * Uses ThreadLocal per-bucket counters on the hot dispatch path so 12+ parallel chunk worker
 * threads experience ZERO cross-core atomic cache-line bouncing.
 */
public final class AdaptiveExecutionEngine {
    public enum Strategy {
        JAVA_FAST,
        NATIVE_SIMD
    }

    public static final int BUCKET_SMALL = 0;   // < 256 work units
    public static final int BUCKET_MEDIUM = 1;  // 256 .. 2047 work units
    public static final int BUCKET_LARGE = 2;   // >= 2048 work units
    public static final int BUCKET_COUNT = 3;

    private static final int WARMUP_PER_STRATEGY = 24;
    private static final double EMA_ALPHA = 0.15;
    private static final double SWITCH_HYSTERESIS = 0.92;   // challenger must be >= 8% faster
    private static final double ROLLBACK_THRESHOLD = 1.12;  // active > 12% slower triggers rollback
    private static final long COOLDOWN_CALLS = 512L;
    private static final long PROBE_INTERVAL = 2048L;
    private static final long PROBE_MASK = PROBE_INTERVAL - 1L;

    public record BucketSnapshot(
            int bucket,
            Strategy active,
            double javaEmaNs,
            double nativeEmaNs,
            long totalCalls,
            long switches,
            long rollbacks
    ) {}

    private static final class BucketState {
        volatile Strategy active = Strategy.JAVA_FAST;
        volatile boolean warmedUp = false;
        volatile double javaEmaNs = 0.0;
        volatile double nativeEmaNs = 0.0;
        final AtomicInteger warmupClaim = new AtomicInteger(0);
        final LongAdder calls = new LongAdder();
        int javaSamples = 0;
        int nativeSamples = 0;
        long lastSwitchCall = -COOLDOWN_CALLS;
        long switches = 0L;
        long rollbacks = 0L;
    }

    private volatile boolean enabled;
    private final double switchHysteresis;
    private volatile boolean clientBoostGuard = false;
    private final BucketState[] buckets = new BucketState[BUCKET_COUNT];
    private final ThreadLocal<long[]> localCounters = ThreadLocal.withInitial(() -> new long[BUCKET_COUNT]);

    public AdaptiveExecutionEngine(boolean enabled) {
        this(enabled, SWITCH_HYSTERESIS);
    }

    public AdaptiveExecutionEngine(boolean enabled, double switchHysteresis) {
        this.enabled = enabled;
        this.switchHysteresis = Math.max(0.50, Math.min(0.99, switchHysteresis));
        for (int i = 0; i < BUCKET_COUNT; i++) {
            buckets[i] = new BucketState();
        }
    }

    /**
     * When enabled (active 3D client rendering under power-aware AUTO/JAVA_PREFERRED policy),
     * routes background noise kernels to JAVA_FAST so multi-threaded 256-bit AVX2 execution
     * does not throttle the single-core render thread's boost frequency under PPT/TDP limits.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return this.enabled;
    }

    public void setClientBoostGuard(boolean active) {
        this.clientBoostGuard = active;
    }

    public boolean isClientBoostGuardActive() {
        return this.clientBoostGuard;
    }

    public double switchHysteresis() {
        return this.switchHysteresis;
    }

    public static int bucketForSamples(int totalWorkUnits) {
        if (totalWorkUnits < 256) return BUCKET_SMALL;
        if (totalWorkUnits < 2048) return BUCKET_MEDIUM;
        return BUCKET_LARGE;
    }

    /**
     * Zero-contention dispatch selector.
     * Return codes:
     *   0 = JAVA_FAST (untimed)
     *   1 = NATIVE_SIMD (untimed)
     *   2 = JAVA_FAST (measure and call recordSample)
     *   3 = NATIVE_SIMD (measure and call recordSample)
     */
    public int beginDispatch(int bucket, boolean nativeAvailable) {
        if (!nativeAvailable || clientBoostGuard) {
            return 0;
        }
        if (!enabled) {
            return bucket >= BUCKET_MEDIUM ? 1 : 0;
        }

        BucketState b = buckets[bucket];
        if (!b.warmedUp) {
            int claim = b.warmupClaim.incrementAndGet();
            b.calls.increment();
            if (claim <= WARMUP_PER_STRATEGY * 2) {
                return (claim & 1) == 0 ? 3 : 2;
            }
        }

        long[] counters = localCounters.get();
        long local = ++counters[bucket];
        long mod = local & PROBE_MASK;
        if (mod == 0L) {
            b.calls.add(PROBE_INTERVAL);
            return b.active == Strategy.NATIVE_SIMD ? 3 : 2;
        }
        if (mod == 1L && local > PROBE_INTERVAL) {
            return b.active == Strategy.NATIVE_SIMD ? 2 : 3;
        }
        return b.active == Strategy.NATIVE_SIMD ? 1 : 0;
    }

    public synchronized void recordSample(int bucket, Strategy strategy, long durationNanos) {
        if (durationNanos <= 0L) {
            return;
        }
        BucketState b = buckets[bucket];
        if (strategy == Strategy.JAVA_FAST) {
            b.javaSamples++;
            double clamped = (b.javaSamples >= 4 && b.javaEmaNs > 0.0)
                    ? Math.min(durationNanos, b.javaEmaNs * 4.0) : durationNanos;
            b.javaEmaNs = (b.javaSamples == 1) ? clamped : (b.javaEmaNs * (1.0 - EMA_ALPHA) + clamped * EMA_ALPHA);
        } else {
            b.nativeSamples++;
            double clamped = (b.nativeSamples >= 4 && b.nativeEmaNs > 0.0)
                    ? Math.min(durationNanos, b.nativeEmaNs * 4.0) : durationNanos;
            b.nativeEmaNs = (b.nativeSamples == 1) ? clamped : (b.nativeEmaNs * (1.0 - EMA_ALPHA) + clamped * EMA_ALPHA);
        }

        if (b.javaSamples < WARMUP_PER_STRATEGY || b.nativeSamples < WARMUP_PER_STRATEGY) {
            return;
        }
        b.warmedUp = true;

        long nowCall = Math.max(b.calls.sum(), b.javaSamples + b.nativeSamples);
        if (b.active == Strategy.NATIVE_SIMD && b.nativeEmaNs > b.javaEmaNs * ROLLBACK_THRESHOLD) {
            b.active = Strategy.JAVA_FAST;
            b.lastSwitchCall = nowCall;
            b.switches++;
            b.rollbacks++;
            return;
        }

        if (nowCall - b.lastSwitchCall < COOLDOWN_CALLS) {
            return;
        }

        if (b.active == Strategy.JAVA_FAST && b.nativeEmaNs < b.javaEmaNs * switchHysteresis) {
            b.active = Strategy.NATIVE_SIMD;
            b.lastSwitchCall = nowCall;
            b.switches++;
        } else if (b.active == Strategy.NATIVE_SIMD && b.javaEmaNs < b.nativeEmaNs * switchHysteresis) {
            b.active = Strategy.JAVA_FAST;
            b.lastSwitchCall = nowCall;
            b.switches++;
        }
    }

    public BucketSnapshot snapshot(int bucket) {
        BucketState b = buckets[bucket];
        long total = Math.max(b.calls.sum(), b.javaSamples + b.nativeSamples);
        return new BucketSnapshot(bucket, b.active, b.javaEmaNs, b.nativeEmaNs, total, b.switches, b.rollbacks);
    }

    public String summary() {
        StringBuilder sb = new StringBuilder();
        if (clientBoostGuard) {
            sb.append("boostGuard=ON | ");
        }
        String[] names = {"SMALL", "MED", "LARGE"};
        for (int i = 0; i < BUCKET_COUNT; i++) {
            BucketSnapshot s = snapshot(i);
            if (i > 0) sb.append(" | ");
            sb.append(String.format(Locale.ROOT, "%s=%s(j=%.0fns,n=%.0fns,calls>=%d,sw=%d,rb=%d)",
                    names[i], s.active(), s.javaEmaNs(), s.nativeEmaNs(), s.totalCalls(), s.switches(), s.rollbacks()));
        }
        return sb.toString();
    }
}
