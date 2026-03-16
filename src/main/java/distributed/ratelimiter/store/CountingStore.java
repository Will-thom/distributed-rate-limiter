package distributed.ratelimiter.store;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

public class CountingStore extends FakeDistributedKeyValueStore {

    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public CompletableFuture<Integer> incrementByAndExpire(
            String key,
            int delta,
            int expirationSeconds) {

        calls.incrementAndGet();

        return super.incrementByAndExpire(key, delta, expirationSeconds);
    }

    public int getCalls() {
        return calls.get();
    }
}