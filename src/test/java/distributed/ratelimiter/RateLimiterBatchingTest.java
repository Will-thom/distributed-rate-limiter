package distributed.ratelimiter;

import distributed.ratelimiter.config.RateLimiterConfig;
import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;
import distributed.ratelimiter.store.CountingStore;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RateLimiterBatchingTest {

    @Test
    void shouldBatchRequestsBeforeCallingDatastore() throws Exception {

        System.out.println("\n===== Batching Efficiency Test =====");

        CountingStore store = new CountingStore();

        DistributedHighThroughputRateLimiter limiter =
                new DistributedHighThroughputRateLimiter(
                        store,
                        RateLimiterConfig.defaultConfig()
                );

        int requests = 1000;
        int limit = 10000;

        for (int i = 0; i < requests; i++) {

            limiter.isAllowed("client-batching", limit).get();
        }

        int calls = store.getCalls();

        System.out.println("Requests sent: " + requests);
        System.out.println("Datastore calls: " + calls);
        System.out.println("Batch efficiency (requests per datastore call): "
                + (requests / Math.max(calls, 1)));
        System.out.println("====================================\n");

        assertTrue(calls < requests);
    }
}