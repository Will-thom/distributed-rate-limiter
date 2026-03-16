package distributed.ratelimiter.benchmark;

import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

public class RateLimiterBenchmark {

    public static void runBenchmark(
            DistributedHighThroughputRateLimiter limiter,
            int keySpace,
            int limit,
            int threads,
            int durationSeconds) throws Exception {

        ExecutorService executor = Executors.newFixedThreadPool(threads);

        AtomicLong total = new AtomicLong();

        long end = System.currentTimeMillis() + durationSeconds * 1000;

        Runnable worker = () -> {

            try {

                while (System.currentTimeMillis() < end) {

                    String key = "client-" +
                            ThreadLocalRandom.current().nextInt(keySpace);

                    limiter.isAllowed(key, limit).get();

                    total.incrementAndGet();
                }

            } catch (Exception ignored) {}
        };

        for (int i = 0; i < threads; i++) {
            executor.submit(worker);
        }

        executor.shutdown();
        executor.awaitTermination(durationSeconds + 5, TimeUnit.SECONDS);

        System.out.println("Total requests: " + total.get());
    }
}