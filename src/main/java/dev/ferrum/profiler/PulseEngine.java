package dev.ferrum.profiler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Low-overhead telemetry engine collecting frame intervals, server MSPT,
 * section compilation durations, and JVM memory/GC snapshots.
 * All aggregation runs off the render and server threads.
 */
public final class PulseEngine {
    public record Snapshot(
            long totalFrames,
            long totalTicks,
            long totalSectionCompiles,
            LatencyStats frameStats,
            LatencyStats tickStats,
            LatencyStats sectionCompileStats,
            MemoryTelemetry memory,
            String bottleneck
    ) {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Pulse");

    private final SampleRingBuffer frameIntervals = new SampleRingBuffer(4096);
    private final SampleRingBuffer tickDurations = new SampleRingBuffer(1024);
    private final SampleRingBuffer sectionCompiles = new SampleRingBuffer(2048);
    private volatile boolean enabled = true;
    private ScheduledExecutorService reporter;

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void recordFrameIntervalNanos(long nanos) {
        if (enabled && nanos > 0L) {
            frameIntervals.recordSingleWriter(nanos);
        }
    }

    public void recordTickNanos(long nanos) {
        if (enabled && nanos > 0L) {
            tickDurations.recordSingleWriter(nanos);
        }
    }

    public void recordSectionCompileNanos(long nanos) {
        if (enabled && nanos > 0L) {
            sectionCompiles.recordConcurrent(nanos);
        }
    }

    public long totalSectionCompiles() {
        return sectionCompiles.totalRecorded();
    }

    public int copyRecentFrameNanos(long[] dest) {
        return frameIntervals.copyLatest(dest);
    }

    public int copyRecentTickNanos(long[] dest) {
        return tickDurations.copyLatest(dest);
    }

    public void resetWindow() {
        frameIntervals.reset();
        tickDurations.reset();
        sectionCompiles.reset();
    }

    public Snapshot captureSnapshot() {
        LatencyStats frames = LatencyStats.fromNanos(frameIntervals.snapshot());
        LatencyStats ticks = LatencyStats.fromNanos(tickDurations.snapshot());
        LatencyStats sections = LatencyStats.fromNanos(sectionCompiles.snapshot());
        MemoryTelemetry mem = MemoryTelemetry.capture();
        String bottleneck = classify(frames, ticks, sections, mem);
        return new Snapshot(
                frameIntervals.totalRecorded(),
                tickDurations.totalRecorded(),
                sectionCompiles.totalRecorded(),
                frames,
                ticks,
                sections,
                mem,
                bottleneck
        );
    }

    public synchronized void startPeriodicReporter(int intervalSeconds) {
        if (reporter != null || intervalSeconds <= 0) {
            return;
        }
        reporter = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ferrum-pulse-reporter");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        reporter.scheduleAtFixedRate(this::logSummary, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
    }

    public synchronized void stop() {
        if (reporter != null) {
            reporter.shutdownNow();
            reporter = null;
        }
    }

    private void logSummary() {
        Snapshot s = captureSnapshot();
        if (s.frameStats().count() > 0) {
            LOGGER.info(String.format(Locale.ROOT,
                    "[Ferrum/Pulse] frames=%d | avg=%.2fms (%.1f FPS) | p50=%.2f | p95=%.2f | p99=%.2f | 1%%low=%.1f | tick=%.2fms | sections=%d (avg=%.2fms) | heap=%d MiB | gc=%d (%dms) | %s",
                    s.totalFrames(), s.frameStats().averageMs(), s.frameStats().averageFps(),
                    s.frameStats().medianMs(), s.frameStats().p95Ms(), s.frameStats().p99Ms(),
                    s.frameStats().onePercentLowFps(), s.tickStats().averageMs(),
                    s.totalSectionCompiles(), s.sectionCompileStats().averageMs(),
                    s.memory().heapUsedMiB(), s.memory().gcCount(), s.memory().gcTimeMs(), s.bottleneck()));
        } else if (s.tickStats().count() > 0) {
            LOGGER.info(String.format(Locale.ROOT,
                    "[Ferrum/Pulse] ticks=%d | MSPT avg=%.2fms p95=%.2fms max=%.2fms | heap=%d MiB | gc=%d (%dms)",
                    s.totalTicks(), s.tickStats().averageMs(), s.tickStats().p95Ms(), s.tickStats().maxMs(),
                    s.memory().heapUsedMiB(), s.memory().gcCount(), s.memory().gcTimeMs()));
        }
    }

    private static String classify(LatencyStats frames, LatencyStats ticks, LatencyStats sections, MemoryTelemetry mem) {
        if (ticks.averageMs() > 40.0) return "SERVER_TICK_BOUND";
        if (frames.count() > 0 && frames.p99Ms() > frames.medianMs() * 2.5) return "FRAME_SPIKE_VARIANCE";
        if (sections.count() > 0 && sections.p95Ms() > 8.0) return "CHUNK_MESH_HEAVY";
        if (mem.heapMaxBytes() > 0 && (double) mem.heapUsedBytes() / mem.heapMaxBytes() > 0.85) return "MEMORY_PRESSURE";
        return "BALANCED";
    }
}
