package dev.ferrum.profiler;

import java.util.Arrays;

/**
 * Exact latency distribution summary computed from nanosecond samples.
 * Uses nearest-rank percentiles and true slowest-tail averages for 1% and 0.1% low FPS.
 */
public record LatencyStats(
        int count,
        double averageMs,
        double medianMs,
        double p95Ms,
        double p99Ms,
        double minMs,
        double maxMs,
        double stdDevMs,
        double averageFps,
        double medianFps,
        double onePercentLowFps,
        double pointOnePercentLowFps
) {
    public static final LatencyStats EMPTY = new LatencyStats(
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    );

    public static LatencyStats fromNanos(long[] rawSamples) {
        if (rawSamples == null || rawSamples.length == 0) {
            return EMPTY;
        }
        long[] sorted = Arrays.copyOf(rawSamples, rawSamples.length);
        Arrays.sort(sorted);
        int n = sorted.length;

        double sumNs = 0.0;
        for (long v : sorted) {
            sumNs += v;
        }
        double meanNs = sumNs / n;

        double varSum = 0.0;
        for (long v : sorted) {
            double d = (v - meanNs) * 1e-6;
            varSum += d * d;
        }
        double stdDevMs = n > 1 ? Math.sqrt(varSum / (n - 1)) : 0.0;

        double avgMs = meanNs * 1e-6;
        double medMs = nearestRank(sorted, 0.50) * 1e-6;
        double p95Ms = nearestRank(sorted, 0.95) * 1e-6;
        double p99Ms = nearestRank(sorted, 0.99) * 1e-6;
        double minMs = sorted[0] * 1e-6;
        double maxMs = sorted[n - 1] * 1e-6;

        double onePctTailAvgMs = slowestTailMeanNs(sorted, 0.01) * 1e-6;
        double pointOnePctTailAvgMs = slowestTailMeanNs(sorted, 0.001) * 1e-6;

        return new LatencyStats(
                n,
                avgMs,
                medMs,
                p95Ms,
                p99Ms,
                minMs,
                maxMs,
                stdDevMs,
                fpsFromMs(avgMs),
                fpsFromMs(medMs),
                fpsFromMs(onePctTailAvgMs),
                fpsFromMs(pointOnePctTailAvgMs)
        );
    }

    private static long nearestRank(long[] sorted, double quantile) {
        int idx = (int) Math.ceil(quantile * sorted.length) - 1;
        if (idx < 0) idx = 0;
        if (idx >= sorted.length) idx = sorted.length - 1;
        return sorted[idx];
    }

    private static double slowestTailMeanNs(long[] sorted, double fraction) {
        int tailCount = Math.max(1, (int) Math.ceil(sorted.length * fraction));
        int start = sorted.length - tailCount;
        double sum = 0.0;
        for (int i = start; i < sorted.length; i++) {
            sum += sorted[i];
        }
        return sum / tailCount;
    }

    private static double fpsFromMs(double ms) {
        return ms > 0.0 ? 1000.0 / ms : 0.0;
    }
}
