package distributed.ratelimiter;

import distributed.ratelimiter.config.RateLimiterConfig;
import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;
import distributed.ratelimiter.store.FakeDistributedKeyValueStore;

import org.junit.jupiter.api.Test;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class RateLimiterStressTest {

    @Test
    void continuousLoadBenchmark() throws Exception {

        System.out.println("\n===== Continuous Stress Benchmark =====");

        FakeDistributedKeyValueStore store = new FakeDistributedKeyValueStore();

        DistributedHighThroughputRateLimiter limiter =
                new DistributedHighThroughputRateLimiter(
                        store,
                        RateLimiterConfig.defaultConfig()
                );

        int threads = Runtime.getRuntime().availableProcessors() * 2;
        int limit = 10_000_000;

        ExecutorService executor = Executors.newFixedThreadPool(threads);

        AtomicInteger totalRequests = new AtomicInteger();
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        long benchmarkDurationMillis = 10_000;

        Runnable worker = () -> {

            try {

                start.await();

                long endTime = System.currentTimeMillis() + benchmarkDurationMillis;

                while (System.currentTimeMillis() < endTime) {

                    boolean result = limiter.isAllowed("stress-client", limit).get();

                    totalRequests.incrementAndGet();

                    if (result) {
                        allowed.incrementAndGet();
                    } else {
                        rejected.incrementAndGet();
                    }
                }

            } catch (Exception e) {

                fail("Unexpected exception: " + e.getMessage());

            } finally {

                done.countDown();
            }
        };

        for (int i = 0; i < threads; i++) {
            executor.submit(worker);
        }

        long startTime = System.currentTimeMillis();

        start.countDown();

        done.await();

        long endTime = System.currentTimeMillis();

        executor.shutdown();

        long duration = endTime - startTime;

        double throughput = (totalRequests.get() * 1000.0) / duration;

        System.out.println("Threads: " + threads);
        System.out.println("Benchmark duration (ms): " + duration);
        System.out.println("Total requests: " + totalRequests.get());
        System.out.println("Allowed: " + allowed.get());
        System.out.println("Rejected: " + rejected.get());
        System.out.println("Throughput (req/sec): " + (long) throughput);

        System.out.println("========================================\n");

        assertTrue(totalRequests.get() > 0);
    }
}