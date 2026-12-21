package dev.flowguard;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

// Test reference for one process. Each instance owns its own client balances.
final class MemoryLimiter implements RateLimiter {
    private record State(long balance, long updated) {}
    private final Map<String, State> states = new HashMap<>();
    private final Bucket bucket;
    private final LongSupplier millis;

    MemoryLimiter(Bucket bucket, LongSupplier millis) {
        this.bucket = bucket;
        this.millis = millis;
    }

    public synchronized Decision acquire(String client) {
        long capacity = bucket.capacity() * 1000L;
        long now = millis.getAsLong();
        var old = states.getOrDefault(client, new State(capacity, now));
        now = Math.max(now, old.updated());
        int rate = bucket.refillPerSecond();
        long elapsed = Math.min(now - old.updated(), Math.ceilDiv(capacity, rate));
        long balance = Math.min(capacity, old.balance() + elapsed * rate);
        long retry = 0;
        if (balance >= 1000) {
            balance -= 1000;
        } else {
            retry = Math.ceilDiv(1000 - balance, rate);
        }
        states.put(client, new State(balance, now));
        return new Decision(balance / 1000, retry);
    }
}
