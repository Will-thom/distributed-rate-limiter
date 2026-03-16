package distributed.ratelimiter;

import distributed.ratelimiter.config.RateLimiterConfig;
import distributed.ratelimiter.limiter.DistributedHighThroughputRateLimiter;
import distributed.ratelimiter.store.FakeDistributedKeyValueStore;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RateLimiterBasicTest {

    @Test
    void shouldAllowUntilLimit() throws Exception {

        System.out.println("\n===== Basic Rate Limiter Test =====");

        FakeDistributedKeyValueStore store = new FakeDistributedKeyValueStore();

        DistributedHighThroughputRateLimiter limiter =
                new DistributedHighThroughputRateLimiter(
                        store,
                        RateLimiterConfig.defaultConfig()
                );

        int limit = 10;

        int allowed = 0;
        int rejected = 0;

        for (int i = 0; i < limit + 1; i++) {

            boolean result = limiter.isAllowed("client-basic", limit).get();

            if (result) {
                allowed++;
            } else {
                rejected++;
            }
        }

        System.out.println("Limit: " + limit);
        System.out.println("Allowed requests: " + allowed);
        System.out.println("Rejected requests: " + rejected);
        System.out.println("====================================\n");

        assertEquals(limit, allowed);
        assertEquals(1, rejected);
    }
}