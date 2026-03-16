package distributed.ratelimiter.benchmark;

import distributed.ratelimiter.config.RateLimiterConfig;
import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;
import distributed.ratelimiter.store.FakeDistributedKeyValueStore;

public class BenchmarkRunner {

    public static void main(String[] args) throws Exception {

        FakeDistributedKeyValueStore store =
                new FakeDistributedKeyValueStore();

        DistributedHighThroughputRateLimiter limiter =
                new DistributedHighThroughputRateLimiter(
                        store,
                        RateLimiterConfig.defaultConfig()
                );

        RateLimiterBenchmark.runBenchmark(
                limiter,
                1000,
                1000000,
                32,
                10
        );
    }
}