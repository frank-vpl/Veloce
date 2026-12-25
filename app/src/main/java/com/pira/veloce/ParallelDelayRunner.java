package com.pira.veloce;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded, completion-ordered URL probes. No head-of-line blocking behind slow servers. */
public final class ParallelDelayRunner {
    private ParallelDelayRunner() {}

    public static final int MAX_CONCURRENT = 32;

    /** Cancellation also closes live sockets: interrupting a blocking read alone doesn't. */
    public static final class Cancellation {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final Set<Closeable> open = new HashSet<>();

        public boolean isCancelled() { return cancelled.get(); }

        public synchronized void register(Closeable resource) throws IOException {
            if (isCancelled()) {
                resource.close();
                throw new IOException("Stopped");
            }
            open.add(resource);
        }

        public synchronized void unregister(Closeable resource) {
            open.remove(resource);
        }

        public void cancel() {
            List<Closeable> resources;
            synchronized (this) {
                cancelled.set(true);
                resources = new ArrayList<>(open);
                open.clear();
            }
            for (Closeable resource : resources) {
                try { resource.close(); } catch (IOException ignored) {}
            }
        }
    }

    public interface Probe<T, R> { R measure(T item) throws Exception; }
    public interface Report<T, R> { void result(T item, R value); }

    private static final class Result<T, R> {
        final T item;
        final R value;
        Result(T item, R value) { this.item = item; this.value = value; }
    }

    /** At most 32 probes at once; a completed slot immediately starts the next queued probe. */
    public static <T, R> void run(List<T> items, Cancellation cancellation,
                                 Probe<T, R> probe, Report<T, R> report) throws Exception {
        run(items, cancellation, MAX_CONCURRENT, probe, report);
    }

    /**
     * At most {@code concurrency} probes at once (clamped to 1-32);
     * a completed slot immediately starts the next queued probe, so
     * slow servers never hold back the fast ones behind them.
     */
    public static <T, R> void run(List<T> items, Cancellation cancellation, int concurrency,
                                 Probe<T, R> probe, Report<T, R> report) throws Exception {
        if (items.isEmpty() || cancellation.isCancelled()) return;
        int limit = Math.max(1, Math.min(MAX_CONCURRENT, concurrency));
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(items.size(), limit),
            task -> {
                Thread thread = new Thread(task, "veloce-delay");
                thread.setDaemon(true);
                return thread;
            });
        CompletionService<Result<T, R>> completions = new ExecutorCompletionService<>(pool);
        List<Future<Result<T, R>>> futures = new ArrayList<>();
        boolean finished = false;
        try {
            for (T item : items) {
                if (cancellation.isCancelled()) break;
                futures.add(completions.submit(() -> {
                    if (cancellation.isCancelled()) throw new IOException("Stopped");
                    return new Result<>(item, probe.measure(item));
                }));
            }
            for (int remaining = futures.size(); remaining > 0 && !cancellation.isCancelled();) {
                Future<Result<T, R>> done = completions.poll(50, TimeUnit.MILLISECONDS);
                if (done == null) continue;
                --remaining;
                if (cancellation.isCancelled()) break;
                Result<T, R> result = done.get();
                if (!cancellation.isCancelled()) report.result(result.item, result.value);
            }
            finished = !cancellation.isCancelled();
        } finally {
            // Don't leave pending work or a socket read alive when a run ends.
            if (!finished) cancellation.cancel();
            for (Future<?> future : futures) future.cancel(true);
            pool.shutdownNow();
        }
    }

    /** Distinct, stable loopback source per outbound. 127/8 never goes on the network. */
    public static String sourceAddress(int index) {
        if (index < 0 || index >= 65534) throw new IllegalArgumentException("Too many servers");
        int address = index + 1;
        return "127.65." + (address / 256) + "." + (address % 256);
    }
}
