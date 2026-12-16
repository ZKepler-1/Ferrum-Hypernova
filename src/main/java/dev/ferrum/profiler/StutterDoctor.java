package dev.ferrum.profiler;

import dev.ferrum.core.FerrumKernel;
import dev.ferrum.memory.FerrumMemoryStats;

/**
 * Deterministic runtime frame-pacing and stutter analyzer powering {@code /ferrumclient doctor}
 * and the live impact panel inside {@code FerrumConfigScreen}.
 * Performs zero hot-path work; invoked only on explicit user inspection.
 */
public final class StutterDoctor {
    public enum Health {
        EXCELLENT,
        GOOD,
        ATTENTION
    }

    public enum Cause {
        SMOOTH,
        LOW_SAMPLE_COUNT,
        HIGH_MEMORY_PRESSURE,
        GC_STUTTER,
        SERVER_TICK_OVERLOAD,
        CHUNK_MESH_SPIKES,
        FRAME_PACING_VARIANCE
    }

    public record Report(
            Health health,
            Cause cause,
            double averageFps,
            double onePercentLowFps,
            double medianMs,
            double p99Ms,
            double averageMspt,
            int heapPercent,
            long heapUsedMiB,
            long heapMaxMiB,
            long gcCount,
            long gcTimeMs,
            long cowShares,
            double cowMiBSaved,
            long lightShardsPublished,
            String summaryKey,
            String tipKey
    ) {}

    private StutterDoctor() {}

    public static Report diagnose(PulseEngine.Snapshot snap, FerrumKernel kernel) {
        return diagnose(
                snap,
                FerrumMemoryStats.cowShares(),
                FerrumMemoryStats.cowBytesSaved(),
                FerrumMemoryStats.lightShardsPublished(),
                kernel != null && kernel.isPassthrough()
        );
    }

    public static Report diagnose(
            PulseEngine.Snapshot snap,
            long cowShares,
            long cowBytesSaved,
            long lightShardsPublished,
            boolean passthrough
    ) {
        LatencyStats frames = snap.frameStats();
        LatencyStats ticks = snap.tickStats();
        LatencyStats sections = snap.sectionCompileStats();
        MemoryTelemetry mem = snap.memory();

        long heapMaxMiB = Math.max(1L, mem.heapMaxBytes() / (1024L * 1024L));
        int heapPct = mem.heapMaxBytes() > 0L
                ? (int) Math.min(100L, Math.round((mem.heapUsedBytes() * 100.0) / mem.heapMaxBytes()))
                : 0;
        double cowMiB = cowBytesSaved / (1024.0 * 1024.0);

        Health health;
        Cause cause;
        String summaryKey;
        String tipKey;

        if (frames.count() < 30 && ticks.count() < 20) {
            health = Health.GOOD;
            cause = Cause.LOW_SAMPLE_COUNT;
            summaryKey = "ferrum.doctor.cause.low_samples";
            tipKey = "ferrum.doctor.tip.low_samples";
        } else if (heapPct >= 88) {
            health = Health.ATTENTION;
            cause = Cause.HIGH_MEMORY_PRESSURE;
            summaryKey = "ferrum.doctor.cause.memory_pressure";
            tipKey = "ferrum.doctor.tip.memory_pressure";
        } else if (ticks.count() >= 10 && ticks.averageMs() > 40.0) {
            health = Health.ATTENTION;
            cause = Cause.SERVER_TICK_OVERLOAD;
            summaryKey = "ferrum.doctor.cause.tick_overload";
            tipKey = "ferrum.doctor.tip.tick_overload";
        } else if (frames.count() >= 30 && frames.p99Ms() > Math.max(16.0, frames.medianMs() * 2.5)) {
            health = Health.ATTENTION;
            if (sections.count() >= 10 && sections.p95Ms() > 8.0) {
                cause = Cause.CHUNK_MESH_SPIKES;
                summaryKey = "ferrum.doctor.cause.chunk_mesh";
                tipKey = "ferrum.doctor.tip.chunk_mesh";
            } else if (mem.gcCount() >= 20 && heapPct >= 70) {
                cause = Cause.GC_STUTTER;
                summaryKey = "ferrum.doctor.cause.gc_stutter";
                tipKey = "ferrum.doctor.tip.gc_stutter";
            } else {
                cause = Cause.FRAME_PACING_VARIANCE;
                summaryKey = "ferrum.doctor.cause.frame_variance";
                tipKey = "ferrum.doctor.tip.frame_variance";
            }
        } else if (frames.count() >= 30 && frames.p99Ms() > Math.max(10.0, frames.medianMs() * 1.8)) {
            health = Health.GOOD;
            cause = Cause.FRAME_PACING_VARIANCE;
            summaryKey = "ferrum.doctor.cause.mild_variance";
            tipKey = "ferrum.doctor.tip.mild_variance";
        } else {
            health = Health.EXCELLENT;
            cause = Cause.SMOOTH;
            summaryKey = passthrough ? "ferrum.doctor.cause.smooth_passthrough" : "ferrum.doctor.cause.smooth";
            tipKey = "ferrum.doctor.tip.smooth";
        }

        return new Report(
                health,
                cause,
                frames.averageFps(),
                frames.onePercentLowFps(),
                frames.medianMs(),
                frames.p99Ms(),
                ticks.averageMs(),
                heapPct,
                mem.heapUsedMiB(),
                heapMaxMiB,
                mem.gcCount(),
                mem.gcTimeMs(),
                cowShares,
                cowMiB,
                lightShardsPublished,
                summaryKey,
                tipKey
        );
    }
}
