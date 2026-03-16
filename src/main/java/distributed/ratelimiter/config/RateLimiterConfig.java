package distributed.ratelimiter.config;

public class RateLimiterConfig {

    private final int stripeCount;
    private final int flushThreshold;
    private final int shardCount;
    private final int windowSeconds;

    private final int flushQueueSize;
    private final long keyIdleTimeoutMillis;

    public RateLimiterConfig(
            int stripeCount,
            int flushThreshold,
            int shardCount,
            int windowSeconds,
            int flushQueueSize,
            long keyIdleTimeoutMillis) {

        this.stripeCount = stripeCount;
        this.flushThreshold = flushThreshold;
        this.shardCount = shardCount;
        this.windowSeconds = windowSeconds;
        this.flushQueueSize = flushQueueSize;
        this.keyIdleTimeoutMillis = keyIdleTimeoutMillis;
    }

    public static RateLimiterConfig defaultConfig() {

        return new RateLimiterConfig(
                16,             // striped counters
                100,            // flush threshold
                128,            // datastore shards
                60,             // window seconds
                10000,          // flush queue size
                5 * 60 * 1000   // key idle timeout (5 min)
        );
    }

    public int getStripeCount() {
        return stripeCount;
    }

    public int getFlushThreshold() {
        return flushThreshold;
    }

    public int getShardCount() {
        return shardCount;
    }

    public int getWindowSeconds() {
        return windowSeconds;
    }

    public int getFlushQueueSize() {
        return flushQueueSize;
    }

    public long getKeyIdleTimeoutMillis() {
        return keyIdleTimeoutMillis;
    }
}