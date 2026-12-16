package dev.ferrum.profiler;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StutterDoctorTest {

    @Test
    void copyLatestReturnsChronologicalTailWithoutOverflow() {
        SampleRingBuffer buf = new SampleRingBuffer(16);
        for (int i = 1; i <= 25; i++) {
            buf.recordSingleWriter(i * 1_000_000L);
        }
        long[] dest = new long[5];
        int n = buf.copyLatest(dest);
        assertEquals(5, n);
        assertArrayEquals(new long[]{21_000_000L, 22_000_000L, 23_000_000L, 24_000_000L, 25_000_000L}, dest);
    }

    @Test
    void classifiesSmoothSessionAsExcellent() {
        PulseEngine.Snapshot snap = snapshot(
                new LatencyStats(240, 2.0, 1.9, 2.4, 2.8, 1.5, 3.5, 0.3, 500.0, 526.0, 340.0, 290.0),
                new LatencyStats(40, 8.2, 8.0, 10.5, 12.0, 6.0, 14.0, 1.2, 121.9, 125.0, 83.0, 71.0),
                LatencyStats.EMPTY,
                mem(512, 4096, 4, 45)
        );
        StutterDoctor.Report r = StutterDoctor.diagnose(snap, 120_000L, 80L * 1024L * 1024L, 4200L, false);
        assertEquals(StutterDoctor.Health.EXCELLENT, r.health());
        assertEquals(StutterDoctor.Cause.SMOOTH, r.cause());
        assertEquals("ferrum.doctor.cause.smooth", r.summaryKey());
        assertEquals(80.0, r.cowMiBSaved(), 0.01);
    }

    @Test
    void classifiesMemoryPressureTickOverloadAndMeshSpikesAccurately() {
        PulseEngine.Snapshot memSnap = snapshot(
                new LatencyStats(120, 4.0, 3.5, 6.0, 12.0, 2.0, 40.0, 3.0, 250.0, 285.0, 80.0, 30.0),
                LatencyStats.EMPTY,
                LatencyStats.EMPTY,
                mem(1900, 2048, 32, 820)
        );
        StutterDoctor.Report memRep = StutterDoctor.diagnose(memSnap, 0, 0, 0, false);
        assertEquals(StutterDoctor.Health.ATTENTION, memRep.health());
        assertEquals(StutterDoctor.Cause.HIGH_MEMORY_PRESSURE, memRep.cause());

        PulseEngine.Snapshot tickSnap = snapshot(
                new LatencyStats(120, 4.0, 3.8, 5.0, 6.0, 2.0, 8.0, 0.6, 250.0, 263.0, 166.0, 125.0),
                new LatencyStats(40, 46.5, 45.0, 55.0, 62.0, 35.0, 70.0, 6.0, 21.5, 22.2, 16.0, 14.2),
                LatencyStats.EMPTY,
                mem(1024, 4096, 6, 80)
        );
        StutterDoctor.Report tickRep = StutterDoctor.diagnose(tickSnap, 0, 0, 0, false);
        assertEquals(StutterDoctor.Health.ATTENTION, tickRep.health());
        assertEquals(StutterDoctor.Cause.SERVER_TICK_OVERLOAD, tickRep.cause());

        PulseEngine.Snapshot meshSnap = snapshot(
                new LatencyStats(120, 4.0, 3.0, 9.0, 22.0, 2.0, 35.0, 3.5, 250.0, 333.0, 45.0, 28.0),
                LatencyStats.EMPTY,
                new LatencyStats(30, 5.0, 4.2, 11.5, 16.0, 1.0, 20.0, 2.5, 200.0, 238.0, 62.0, 50.0),
                mem(1024, 4096, 8, 90)
        );
        StutterDoctor.Report meshRep = StutterDoctor.diagnose(meshSnap, 0, 0, 0, false);
        assertEquals(StutterDoctor.Health.ATTENTION, meshRep.health());
        assertEquals(StutterDoctor.Cause.CHUNK_MESH_SPIKES, meshRep.cause());
    }

    @Test
    void flagsLowSamplesGracefully() {
        PulseEngine.Snapshot empty = snapshot(LatencyStats.EMPTY, LatencyStats.EMPTY, LatencyStats.EMPTY, mem(256, 2048, 0, 0));
        StutterDoctor.Report r = StutterDoctor.diagnose(empty, 0, 0, 0, false);
        assertEquals(StutterDoctor.Health.GOOD, r.health());
        assertEquals(StutterDoctor.Cause.LOW_SAMPLE_COUNT, r.cause());
    }

    private static PulseEngine.Snapshot snapshot(LatencyStats frames, LatencyStats ticks, LatencyStats sections, MemoryTelemetry mem) {
        return new PulseEngine.Snapshot(frames.count(), ticks.count(), sections.count(), frames, ticks, sections, mem, "BALANCED");
    }

    private static MemoryTelemetry mem(long usedMiB, long maxMiB, long gcCount, long gcTimeMs) {
        return new MemoryTelemetry(
                usedMiB * 1024L * 1024L,
                usedMiB * 1024L * 1024L,
                maxMiB * 1024L * 1024L,
                64L * 1024L * 1024L,
                gcCount,
                gcTimeMs,
                0L,
                0.25
        );
    }
}
