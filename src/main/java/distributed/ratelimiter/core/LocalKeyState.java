package distributed.ratelimiter.core;

import distributed.ratelimiter.config.RateLimiterConfig;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;

public class LocalKeyState {

    private final LongAdder counter = new LongAdder();

    private final RateLimiterConfig config;

    private final AtomicBoolean flushing = new AtomicBoolean(false);

    private volatile long lastAccessTime;

    public LocalKeyState(RateLimiterConfig config) {

        this.config = config;
        this.lastAccessTime = System.currentTimeMillis();
    }

    public int increment() {

        lastAccessTime = System.currentTimeMillis();

        counter.increment();

        return counter.intValue();
    }

    public boolean shouldFlush() {

        if (counter.sum() < config.getFlushThreshold()) {
            return false;
        }

        return flushing.compareAndSet(false, true);
    }

    public int drain() {

        int delta = counter.intValue();

        counter.reset();

        flushing.set(false);

        return delta;
    }

    public long lastAccessTime() {
        return lastAccessTime;
    }
}