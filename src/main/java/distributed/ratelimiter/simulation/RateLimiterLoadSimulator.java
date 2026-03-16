package distributed.ratelimiter.simulation;

import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;

import java.util.concurrent.*;
import java.util.*;

public class RateLimiterLoadSimulator {

    public static void simulate(
            DistributedHighThroughputRateLimiter limiter,
            String key,
            int limit,
            int threads,
            int requestsPerThread) throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(threads);

        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {

            futures.add(executor.submit(() -> {

                boolean last = true;

                for (int r = 0; r < requestsPerThread; r++) {

                    last = limiter
                            .isAllowed(key, limit)
                            .get();
                }

                return last;
            }));
        }

        executor.shutdown();
        executor.awaitTermination(30, TimeUnit.SECONDS);

        long rejected = futures.stream()
                .filter(f -> {
                    try {
                        return !f.get();
                    } catch (Exception e) {
                        return false;
                    }
                })
                .count();

        System.out.println("Simulation finished.");
        System.out.println("Rejected threads: " + rejected);
    }
}