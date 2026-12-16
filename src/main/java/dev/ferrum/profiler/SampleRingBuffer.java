package dev.ferrum.profiler;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free bounded ring buffer for nanosecond latency samples.
 * Stores each sample BEFORE releasing the write cursor to eliminate phantom-zero reads.
 * Safe for concurrent recording from worker threads (e.g., chunk compilation) and fast single-writer hot paths.
 */
public final class SampleRingBuffer {
    private static final VarHandle LONG_ARRAY_HANDLE = MethodHandles.arrayElementVarHandle(long[].class);

    private final long[] ring;
    private final int mask;
    private final AtomicLong writeSeq = new AtomicLong(0L);
    private final AtomicLong publishedSeq = new AtomicLong(0L);

    public SampleRingBuffer(int powerOfTwoCapacity) {
        if (powerOfTwoCapacity <= 0 || (powerOfTwoCapacity & (powerOfTwoCapacity - 1)) != 0) {
            throw new IllegalArgumentException("Capacity must be a positive power of two: " + powerOfTwoCapacity);
        }
        this.ring = new long[powerOfTwoCapacity];
        this.mask = powerOfTwoCapacity - 1;
    }

    /**
     * Single-writer fast path (zero CAS on x86_64): writes slot with release visibility, then publishes count.
     */
    public void recordSingleWriter(long valueNanos) {
        if (valueNanos <= 0L) {
            return;
        }
        long seq = publishedSeq.getPlain();
        LONG_ARRAY_HANDLE.setOpaque(ring, (int) (seq & mask), valueNanos);
        publishedSeq.setRelease(seq + 1L);
    }

    /**
     * Multi-writer path for worker threads (e.g., chunk section builders).
     */
    public void recordConcurrent(long valueNanos) {
        if (valueNanos <= 0L) {
            return;
        }
        long seq = writeSeq.getAndIncrement();
        LONG_ARRAY_HANDLE.setRelease(ring, (int) (seq & mask), valueNanos);
        publishedSeq.accumulateAndGet(seq + 1L, Math::max);
    }

    public long totalRecorded() {
        return publishedSeq.getAcquire();
    }

    public int capacity() {
        return ring.length;
    }

    public long[] snapshot() {
        long end = publishedSeq.getAcquire();
        int count = (int) Math.min(end, ring.length);
        if (count == 0) {
            return new long[0];
        }
        long[] out = new long[count];
        long start = end - count;
        int valid = 0;
        for (int i = 0; i < count; i++) {
            long v = (long) LONG_ARRAY_HANDLE.getAcquire(ring, (int) ((start + i) & mask));
            if (v > 0L) {
                out[valid++] = v;
            }
        }
        if (valid == count) {
            return out;
        }
        long[] trimmed = new long[valid];
        System.arraycopy(out, 0, trimmed, 0, valid);
        return trimmed;
    }

    /**
     * Zero-allocation copy of up to {@code dest.length} most recent valid samples in
     * chronological order ({@code oldest -> newest}). Ideal for periodic HUD rendering.
     */
    public int copyLatest(long[] dest) {
        if (dest == null || dest.length == 0) {
            return 0;
        }
        long end = publishedSeq.getAcquire();
        int available = (int) Math.min(end, ring.length);
        int count = Math.min(available, dest.length);
        if (count <= 0) {
            return 0;
        }
        long start = end - count;
        int valid = 0;
        for (int i = 0; i < count; i++) {
            long v = (long) LONG_ARRAY_HANDLE.getAcquire(ring, (int) ((start + i) & mask));
            if (v > 0L) {
                dest[valid++] = v;
            }
        }
        return valid;
    }

    public void reset() {
        writeSeq.set(0L);
        publishedSeq.setRelease(0L);
    }
}
