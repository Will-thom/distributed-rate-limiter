package distributed.ratelimiter;

import distributed.ratelimiter.config.RateLimiterConfig;
import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;
import distributed.ratelimiter.store.FakeDistributedKeyValueStore;

import org.junit.jupiter.api.Test;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class RateLimiterConcurrencyTest {

    @Test
    void shouldHandleConcurrentRequests() throws Exception {

        System.out.println("\n===== Concurrency Test =====");

        FakeDistributedKeyValueStore store = new FakeDistributedKeyValueStore();

        DistributedHighThroughputRateLimiter limiter =
                new DistributedHighThroughputRateLimiter(
                        store,
                        RateLimiterConfig.defaultConfig()
                );

        int threads = 32;
        int requestsPerThread = 1000;
        int limit = 50000;

        ExecutorService executor = Executors.newFixedThreadPool(threads);

        AtomicInteger allowedCount = new AtomicInteger();
        AtomicInteger rejectedCount = new AtomicInteger();

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threads);

        long startTime = System.currentTimeMillis();

        Runnable worker = () -> {

            try {

                startLatch.await();

                for (int i = 0; i < requestsPerThread; i++) {

                    boolean allowed =
                            limiter.isAllowed("client-concurrent", limit).get();

                    if (allowed) {
                        allowedCount.incrementAndGet();
                    } else {
                        rejectedCount.incrementAndGet();
                    }
                }

            } catch (Exception e) {

                fail("Unexpected exception: " + e.getMessage());

            } finally {

                doneLatch.countDown();
            }
        };

        for (int i = 0; i < threads; i++) {
            executor.submit(worker);
        }

        startLatch.countDown();

        doneLatch.await();

        long endTime = System.currentTimeMillis();

        executor.shutdown();

        int totalRequests = threads * requestsPerThread;

        System.out.println("Threads: " + threads);
        System.out.println("Requests per thread: " + requestsPerThread);
        System.out.println("Total requests: " + totalRequests);
        System.out.println("Allowed: " + allowedCount.get());
        System.out.println("Rejected: " + rejectedCount.get());
        System.out.println("Execution time (ms): " + (endTime - startTime));
        System.out.println("====================================\n");

        assertEquals(totalRequests,
                allowedCount.get() + rejectedCount.get());

        assertTrue(allowedCount.get() > 0);
    }
}