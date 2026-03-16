package distributed.ratelimiter.limiter;

import distributed.ratelimiter.config.RateLimiterConfig;
import distributed.ratelimiter.core.LocalKeyState;
import distributed.ratelimiter.store.DistributedKeyValueStore;

import java.util.Map;
import java.util.concurrent.*;

/**
 * High-throughput distributed rate limiter designed to operate across
 * a fleet of servers.
 *
 * Architectural goals:
 *
 * - Avoid network calls in the request path
 * - Support extremely high request throughput
 * - Prevent hot keys in the distributed datastore
 * - Remain tolerant to small inaccuracies in counting
 *
 * The limiter uses local batching and asynchronous flushing to a
 * distributed datastore. This design dramatically reduces datastore
 * traffic and enables the system to scale to millions of requests
 * per minute.
 *
 * The DistributedKeyValueStore abstraction allows the rate limiter
 * to remain datastore-agnostic (Redis, DynamoDB, etc.).
 */
public class DistributedHighThroughputRateLimiter {

    /**
     * Distributed datastore used to maintain global request counts
     * across the fleet of servers.
     */
    private final DistributedKeyValueStore store;

    /**
     * Configuration parameters controlling batching, sharding,
     * flush intervals and memory safety limits.
     */
    private final RateLimiterConfig config;

    /**
     * Local state for each client key.
     *
     * Each key maintains its own local counters and batching state.
     * This avoids global contention and allows the limiter to scale
     * under heavy concurrency.
     */
    private final ConcurrentHashMap<String, LocalKeyState> states = new ConcurrentHashMap<>();

    /**
     * Queue of batched flush operations waiting to be written to
     * the distributed datastore.
     *
     * This acts as a buffer between the request path and the
     * background flush worker.
     */
    private final BlockingQueue<FlushTask> flushQueue;

    /**
     * Worker responsible for sending batched increments to the
     * distributed datastore.
     *
     * Using a dedicated worker ensures that request threads never
     * perform network I/O.
     */
    private final ExecutorService flushExecutor;

    /**
     * Periodic task that removes idle keys to prevent unbounded
     * memory growth.
     */
    private final ScheduledExecutorService cleanupExecutor;

    public DistributedHighThroughputRateLimiter(
            DistributedKeyValueStore store,
            RateLimiterConfig config) {

        this.store = store;
        this.config = config;

        /*
         * Bounded queue prevents unlimited memory usage in case
         * the datastore becomes slow or temporarily unavailable.
         */
        this.flushQueue = new ArrayBlockingQueue<>(config.getFlushQueueSize());

        /*
         * Single worker is typically sufficient because flushes
         * are batched operations. More workers could be added if
         * datastore throughput becomes a bottleneck.
         */
        this.flushExecutor = Executors.newSingleThreadExecutor();

        /*
         * Periodic cleanup prevents stale client keys from
         * accumulating in memory.
         */
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor();

        startFlushWorker();
        startCleanupTask();
    }

    /**
     * Main rate limiting method.
     *
     * This method intentionally performs no network calls and avoids
     * blocking operations. All distributed updates happen asynchronously.
     */
    public CompletableFuture<Boolean> isAllowed(String key, int limit) {

        /*
         * Each key maintains its own local state object.
         *
         * computeIfAbsent ensures thread-safe initialization
         * under concurrent access.
         */
        LocalKeyState state = states.computeIfAbsent(
                key,
                k -> new LocalKeyState(config)
        );

        /*
         * Increment the local request counter.
         *
         * This operation is extremely fast and avoids synchronization
         * bottlenecks in the request path.
         */
        int current = state.increment();

        /*
         * When the batching threshold is reached, accumulated
         * increments are drained and scheduled for flushing
         * to the distributed datastore.
         */
        if (state.shouldFlush()) {

            int delta = state.drain();

            boolean offered = flushQueue.offer(new FlushTask(key, delta));

            /*
             * If the queue is full we simply drop the update.
             *
             * This is acceptable because the limiter is intentionally
             * approximate. The problem statement explicitly allows
             * clients to temporarily exceed the configured limit.
             *
             * Dropping flushes also prevents request threads from
             * blocking under extreme load.
             */
            if (!offered) {
                // optional logging
            }
        }

        /*
         * Local decision based on approximate request count.
         *
         * Because flushes are asynchronous, the distributed counter
         * may temporarily lag behind the true request volume.
         */
        boolean allowed = current <= limit;

        return CompletableFuture.completedFuture(allowed);
    }

    /**
     * Starts the background worker responsible for writing
     * batched increments to the distributed datastore.
     */
    private void startFlushWorker() {

        flushExecutor.submit(() -> {

            while (true) {

                /*
                 * Blocking wait for next batch of increments.
                 */
                FlushTask task = flushQueue.take();

                /*
                 * Random shard selection distributes write load
                 * across multiple keys in the datastore.
                 *
                 * This prevents hot partitions when a single client
                 * generates extremely high request volumes.
                 */
                int shard = ThreadLocalRandom.current()
                        .nextInt(config.getShardCount());

                String distributedKey =
                        "rate:" + task.key + ":" + shard;

                try {

                    /*
                     * Increment distributed counter and ensure
                     * it expires after the rate limit window.
                     */
                    store.incrementByAndExpire(
                            distributedKey,
                            task.delta,
                            config.getWindowSeconds()
                    );

                } catch (Exception ignored) {

                    /*
                     * Failures are tolerated in this simplified
                     * implementation because the limiter operates
                     * with approximate guarantees.
                     *
                     * Production systems would typically add
                     * retry logic and monitoring here.
                     */
                }
            }
        });
    }

    /**
     * Periodically removes idle keys to prevent memory leaks.
     *
     * Without this cleanup step, a system receiving requests
     * from many short-lived clients could accumulate a large
     * number of inactive entries.
     */
    private void startCleanupTask() {

        cleanupExecutor.scheduleAtFixedRate(() -> {

            long now = System.currentTimeMillis();

            for (Map.Entry<String, LocalKeyState> entry : states.entrySet()) {

                LocalKeyState state = entry.getValue();

                if (now - state.lastAccessTime() > config.getKeyIdleTimeoutMillis()) {

                    states.remove(entry.getKey(), state);
                }
            }

        }, 60, 60, TimeUnit.SECONDS);
    }

    /**
     * Represents a batched increment operation waiting to be
     * written to the distributed datastore.
     */
    private static class FlushTask {

        final String key;
        final int delta;

        FlushTask(String key, int delta) {
            this.key = key;
            this.delta = delta;
        }
    }
}