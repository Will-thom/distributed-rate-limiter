package distributed.ratelimiter.store;

import java.util.concurrent.*;

public class FakeDistributedKeyValueStore implements DistributedKeyValueStore {

    private static class Entry {

        int value;
        long expiration;
    }

    private final ConcurrentHashMap<String, Entry> store =
            new ConcurrentHashMap<>();

    @Override
    public CompletableFuture<Integer> incrementByAndExpire(
            String key,
            int delta,
            int expirationSeconds) {

        Entry entry = store.compute(key, (k, v) -> {

            long now = System.currentTimeMillis();

            if (v == null || v.expiration < now) {

                Entry e = new Entry();

                e.value = delta;
                e.expiration = now + expirationSeconds * 1000L;

                return e;
            }

            v.value += delta;

            return v;
        });

        return CompletableFuture.completedFuture(entry.value);
    }
}