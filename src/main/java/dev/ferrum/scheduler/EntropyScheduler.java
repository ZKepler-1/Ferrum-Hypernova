package dev.ferrum.scheduler;

import dev.ferrum.hardware.HardwareCapabilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Bounded, priority-aware, backpressure-enforcing background task scheduler.
 * Strictly for immutable snapshot computation, telemetry/report export, and non-world-mutating work.
 * Guarantees predictable daemon shutdown and zero unbounded queue growth.
 */
public final class EntropyScheduler implements AutoCloseable {
    public enum Priority {
        HIGH(0),
        NORMAL(1),
        LOW(2);

        final int rank;
        Priority(int rank) { this.rank = rank; }
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum/Scheduler");

    private final int maxQueueDepth;
    private final int workerCount;
    private final AtomicInteger pendingCount = new AtomicInteger(0);
    private final AtomicLong seqGen = new AtomicLong(0L);
    private final AtomicLong completedCount = new AtomicLong(0L);
    private final AtomicLong rejectedCount = new AtomicLong(0L);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private volatile ThreadPoolExecutor executor;

    public EntropyScheduler(HardwareCapabilities hardware, int configuredThreads, int maxQueueDepth) {
        this.workerCount = configuredThreads > 0
                ? Math.max(1, Math.min(configuredThreads, hardware.logicalProcessors()))
                : hardware.recommendedWorkerThreads();
        this.maxQueueDepth = Math.max(8, maxQueueDepth);
    }

    private ThreadPoolExecutor getOrCreateExecutor() {
        ThreadPoolExecutor exec = this.executor;
        if (exec != null) {
            return exec;
        }
        synchronized (this) {
            exec = this.executor;
            if (exec != null || this.closed.get()) {
                return exec;
            }
            AtomicInteger threadId = new AtomicInteger(1);
            ThreadFactory tf = r -> {
                Thread t = new Thread(r, "ferrum-entropy-" + threadId.getAndIncrement());
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            };
            exec = new ThreadPoolExecutor(
                    this.workerCount,
                    this.workerCount,
                    30L,
                    TimeUnit.SECONDS,
                    new PriorityBlockingQueue<>(),
                    tf
            );
            exec.allowCoreThreadTimeOut(true);
            this.executor = exec;
            LOGGER.info("[Ferrum/Scheduler] Initialized lazy pool ({} workers, bounded queue={})", workerCount, maxQueueDepth);
            return exec;
        }
    }

    public boolean isInitialized() {
        return this.executor != null;
    }

    public <T> CompletableFuture<T> submit(Priority priority, Supplier<T> task) {
        CompletableFuture<T> future = new CompletableFuture<>();
        if (closed.get()) {
            rejectedCount.incrementAndGet();
            future.cancel(false);
            return future;
        }
        int cur = pendingCount.incrementAndGet();
        if (cur > maxQueueDepth) {
            pendingCount.decrementAndGet();
            rejectedCount.incrementAndGet();
            future.completeExceptionally(new BackpressureException("EntropyScheduler queue saturated (" + maxQueueDepth + ")"));
            return future;
        }

        PrioritizedTask<T> wrapped = new PrioritizedTask<>(priority.rank, seqGen.getAndIncrement(), task, future, pendingCount, completedCount);
        try {
            ThreadPoolExecutor exec = getOrCreateExecutor();
            if (exec == null) {
                pendingCount.decrementAndGet();
                rejectedCount.incrementAndGet();
                future.cancel(false);
                return future;
            }
            exec.execute(wrapped);
        } catch (Throwable t) {
            pendingCount.decrementAndGet();
            rejectedCount.incrementAndGet();
            future.completeExceptionally(t);
        }
        return future;
    }

    public CompletableFuture<Void> submit(Priority priority, Runnable task) {
        return submit(priority, () -> {
            task.run();
            return null;
        });
    }

    public int workerCount() { return workerCount; }
    public int pendingCount() { return pendingCount.get(); }
    public long completedCount() { return completedCount.get(); }
    public long rejectedCount() { return rejectedCount.get(); }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        ThreadPoolExecutor exec;
        synchronized (this) {
            exec = this.executor;
        }
        if (exec == null) {
            return;
        }
        exec.shutdown();
        try {
            if (!exec.awaitTermination(2, TimeUnit.SECONDS)) {
                exec.shutdownNow();
            }
        } catch (InterruptedException e) {
            exec.shutdownNow();
            Thread.currentThread().interrupt();
        }
        LOGGER.debug("[Ferrum/Scheduler] Shutdown complete (completed={}, rejected={})",
                completedCount.get(), rejectedCount.get());
    }

    public static final class BackpressureException extends RuntimeException {
        public BackpressureException(String message) {
            super(message);
        }
    }

    private static final class PrioritizedTask<T> implements Runnable, Comparable<PrioritizedTask<?>> {
        final int rank;
        final long seq;
        final Supplier<T> supplier;
        final CompletableFuture<T> future;
        final AtomicInteger pending;
        final AtomicLong completed;

        PrioritizedTask(int rank, long seq, Supplier<T> supplier, CompletableFuture<T> future,
                        AtomicInteger pending, AtomicLong completed) {
            this.rank = rank;
            this.seq = seq;
            this.supplier = supplier;
            this.future = future;
            this.pending = pending;
            this.completed = completed;
        }

        @Override
        public int compareTo(PrioritizedTask<?> o) {
            int c = Integer.compare(this.rank, o.rank);
            return c != 0 ? c : Long.compare(this.seq, o.seq);
        }

        @Override
        public void run() {
            try {
                if (future.isCancelled()) {
                    return;
                }
                T val = supplier.get();
                future.complete(val);
                completed.incrementAndGet();
            } catch (Throwable t) {
                future.completeExceptionally(t);
            } finally {
                pending.decrementAndGet();
            }
        }
    }
}
