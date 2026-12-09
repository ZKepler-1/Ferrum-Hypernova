package dev.ferrum.profiler;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PulseAndStatsTest {
    @Test
    void computesExactNearestRankAndTailLows() {
        long[] samples = new long[1000];
        for (int i = 0; i < 990; i++) samples[i] = 10_000_000L; // 10 ms
        for (int i = 990; i < 1000; i++) samples[i] = 50_000_000L; // 50 ms (slowest 1%)

        LatencyStats stats = LatencyStats.fromNanos(samples);
        assertEquals(1000, stats.count());
        assertEquals(10.4, stats.averageMs(), 1e-6);
        assertEquals(10.0, stats.medianMs(), 1e-6);
        assertEquals(10.0, stats.p95Ms(), 1e-6);
        // Nearest rank for 0.99 of 1000 is index 989 (990th item) = 10 ms
        assertEquals(10.0, stats.p99Ms(), 1e-6);
        // Slowest 1% (10 samples) are all 50 ms -> 20 FPS
        assertEquals(20.0, stats.onePercentLowFps(), 1e-6);
        assertEquals(20.0, stats.pointOnePercentLowFps(), 1e-6);
    }

    @Test
    void ringBufferWrapsWithoutPhantomZeros() {
        SampleRingBuffer buf = new SampleRingBuffer(8);
        for (int i = 1; i <= 25; i++) {
            buf.recordSingleWriter(i * 1_000_000L);
        }
        assertEquals(25, buf.totalRecorded());
        long[] snap = buf.snapshot();
        assertEquals(8, snap.length);
        for (int i = 0; i < 8; i++) {
            assertEquals((18 + i) * 1_000_000L, snap[i]);
        }
    }

    @Test
    void ringBufferRecordingIsFast() {
        SampleRingBuffer buf = new SampleRingBuffer(4096);
        for (int i = 0; i < 200_000; i++) buf.recordSingleWriter(4_000_000L);
        long t0 = System.nanoTime();
        for (int i = 0; i < 2_000_000; i++) buf.recordSingleWriter(4_000_000L);
        double nsPerOp = (System.nanoTime() - t0) / 2_000_000.0;
        assertTrue(nsPerOp < 100.0, "Too slow: " + nsPerOp + " ns/op");
    }
}
