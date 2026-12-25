package com.pira.veloce;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Runs by itself with just JDK 17; also invoked from the Gradle unit tests. */
public final class ParallelDelayRunnerCheck {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void completionOrderAndLimit() throws Exception {
        List<Integer> items = new ArrayList<>();
        for (int i = 0; i < 47; i++) items.add(i);
        List<Integer> results = new ArrayList<>();
        AtomicInteger active = new AtomicInteger(), peak = new AtomicInteger();
        CountDownLatch fastReported = new CountDownLatch(1);
        ParallelDelayRunner.run(items, new ParallelDelayRunner.Cancellation(), item -> {
            int running = active.incrementAndGet();
            peak.accumulateAndGet(running, Math::max);
            try {
                // A slow first result must not prevent a later one from reporting.
                if (item == 0) check(fastReported.await(3, TimeUnit.SECONDS),
                    "a later result was blocked behind the first");
                else Thread.sleep(25L);
                return item;
            } finally { active.decrementAndGet(); }
        }, (item, value) -> {
            check(item.equals(value), "result assigned to the wrong server");
            results.add(item);
            if (item != 0) fastReported.countDown();
        });
        check(results.size() == 47 && new HashSet<>(results).size() == 47,
            "some results were missing or duplicated");
        check(results.get(0) != 0, "slow first server prevented progressive reporting");
        check(peak.get() > 1 && peak.get() <= 32, "invalid peak concurrency " + peak.get());
        System.out.println("PASS: 47 distinct results, peak concurrency " + peak.get() +
            ", slow first server did not block later results");
    }

    public static void selectedConcurrencyLimit() throws Exception {
        List<Integer> items = new ArrayList<>();
        for (int i = 0; i < 20; i++) items.add(i);
        List<Integer> results = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger active = new AtomicInteger(), peak = new AtomicInteger();
        CountDownLatch fastReported = new CountDownLatch(1);
        ParallelDelayRunner.run(items, new ParallelDelayRunner.Cancellation(), 5, item -> {
            int running = active.incrementAndGet();
            peak.accumulateAndGet(running, Math::max);
            try {
                if (item == 0) check(fastReported.await(3, TimeUnit.SECONDS),
                    "a later result was blocked behind the first");
                else Thread.sleep(30L);
                return item;
            } finally { active.decrementAndGet(); }
        }, (item, value) -> {
            check(item.equals(value), "result assigned to the wrong server");
            results.add(item);
            if (item != 0) fastReported.countDown();
        });
        check(results.size() == 20 && new HashSet<>(results).size() == 20,
            "some results were missing or duplicated");
        check(results.get(0) != 0, "slow first server prevented progressive reporting");
        check(peak.get() > 1 && peak.get() <= 5,
            "selected concurrency was not honored, peak " + peak.get());
        System.out.println("PASS: selected concurrency 5 honored, peak " + peak.get() +
            ", queued probes refilled as slots freed");
    }

    public static void cancellationClosesSocket() throws Exception {
        ParallelDelayRunner.Cancellation cancel = new ParallelDelayRunner.Cancellation();
        CountDownLatch reading = new CountDownLatch(1);
        AtomicInteger results = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread runner = new Thread(() -> {
                try {
                    ParallelDelayRunner.run(Collections.singletonList(1), cancel, item -> {
                        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), listener.getLocalPort())) {
                            cancel.register(socket);
                            reading.countDown();
                            try { return socket.getInputStream().read(); }
                            catch (java.io.IOException stopped) { return -1; }
                            finally { cancel.unregister(socket); }
                        }
                    }, (item, value) -> results.incrementAndGet());
                } catch (Throwable ex) { failure.set(ex); }
            });
            runner.setDaemon(true);
            runner.start();
            listener.setSoTimeout(3000);
            try (Socket peer = listener.accept()) {
                check(reading.await(3, TimeUnit.SECONDS), "probe never started");
                cancel.cancel();
                runner.join(1500);
                check(!runner.isAlive(), "Stop did not release the runner");
                check(failure.get() == null, "cancel failed: " + failure.get());
                check(results.get() == 0, "result published after Stop");
                peer.setSoTimeout(1000);
                check(peer.getInputStream().read() == -1, "active socket remained open");
            }
        }
        // A new run has a different cancellation token.
        List<Integer> fresh = new ArrayList<>();
        ParallelDelayRunner.run(Collections.singletonList(2), new ParallelDelayRunner.Cancellation(),
            value -> value, (item, value) -> fresh.add(value));
        check(fresh.equals(Collections.singletonList(2)), "restart did not work");
        System.out.println("PASS: Stop closed blocking socket, no stale result, restart succeeded");
    }

    public static void loopbackRoutesAreDistinct() throws Exception {
        Set<String> addresses = new HashSet<>();
        for (int i = 0; i < 3000; i++) {
            String address = ParallelDelayRunner.sourceAddress(i);
            check(InetAddress.getByName(address).isLoopbackAddress(), "not a loopback address");
            check(addresses.add(address), "duplicate source route");
        }
        // Confirm that separate connections really expose their bound source,
        // not 127.0.0.1. On Android the app also verifies native route mappings.
        try (ServerSocket listener = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))) {
            listener.setSoTimeout(3000);
            for (int i = 0; i < 2; i++) {
                String address = ParallelDelayRunner.sourceAddress(i);
                try (Socket client = new Socket()) {
                    client.bind(new InetSocketAddress(address, 0));
                    client.connect(new InetSocketAddress("127.0.0.1", listener.getLocalPort()), 1000);
                    try (Socket server = listener.accept()) {
                        check(address.equals(server.getInetAddress().getHostAddress()),
                            "loopback source address not preserved");
                    }
                }
            }
        }
        System.out.println("PASS: 3,000 unique loopback routes; bound source preserved on local JVM");
    }

    public static void main(String[] args) throws Exception {
        completionOrderAndLimit();
        selectedConcurrencyLimit();
        cancellationClosesSocket();
        loopbackRoutesAreDistinct();
    }
}
