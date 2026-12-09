package dev.ferrum.profiler;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.ThreadMXBean;
import java.util.List;

/**
 * Snapshot of JVM heap, direct/native buffers, GC pause counts/duration,
 * CPU load, and cumulative thread allocations.
 */
public record MemoryTelemetry(
        long heapUsedBytes,
        long heapCommittedBytes,
        long heapMaxBytes,
        long directUsedBytes,
        long gcCount,
        long gcTimeMs,
        long totalAllocatedBytes,
        double processCpuLoad
) {
    private static final MemoryMXBean MEMORY_BEAN = ManagementFactory.getMemoryMXBean();
    private static final List<BufferPoolMXBean> BUFFER_POOLS = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class);
    private static final List<GarbageCollectorMXBean> GC_BEANS = ManagementFactory.getGarbageCollectorMXBeans();
    private static final ThreadMXBean THREAD_BEAN = ManagementFactory.getThreadMXBean();
    private static final OperatingSystemMXBean OS_BEAN = ManagementFactory.getOperatingSystemMXBean();

    public static MemoryTelemetry capture() {
        MemoryUsage heap = MEMORY_BEAN.getHeapMemoryUsage();
        long direct = 0L;
        for (BufferPoolMXBean pool : BUFFER_POOLS) {
            if ("direct".equals(pool.getName())) {
                direct += Math.max(0L, pool.getMemoryUsed());
            }
        }
        long gcCount = 0L;
        long gcTime = 0L;
        for (GarbageCollectorMXBean gc : GC_BEANS) {
            long c = gc.getCollectionCount();
            long t = gc.getCollectionTime();
            if (c > 0) gcCount += c;
            if (t > 0) gcTime += t;
        }
        long allocated = captureTotalAllocatedBytes();
        double cpuLoad = captureProcessCpuLoad();
        return new MemoryTelemetry(
                heap.getUsed(),
                heap.getCommitted(),
                heap.getMax(),
                direct,
                gcCount,
                gcTime,
                allocated,
                cpuLoad
        );
    }

    private static long captureTotalAllocatedBytes() {
        if (THREAD_BEAN instanceof com.sun.management.ThreadMXBean sunThread
                && sunThread.isThreadAllocatedMemorySupported()
                && sunThread.isThreadAllocatedMemoryEnabled()) {
            long[] ids = sunThread.getAllThreadIds();
            long[] bytes = sunThread.getThreadAllocatedBytes(ids);
            long total = 0L;
            for (long b : bytes) {
                if (b > 0L) total += b;
            }
            return total;
        }
        return -1L;
    }

    private static double captureProcessCpuLoad() {
        if (OS_BEAN instanceof com.sun.management.OperatingSystemMXBean sunOs) {
            double v = sunOs.getProcessCpuLoad();
            return v >= 0.0 ? v : -1.0;
        }
        return -1.0;
    }

    public long heapUsedMiB() {
        return heapUsedBytes / (1024L * 1024L);
    }

    public long directUsedMiB() {
        return directUsedBytes / (1024L * 1024L);
    }
}
