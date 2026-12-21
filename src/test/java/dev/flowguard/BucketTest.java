package dev.flowguard;

import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BucketTest {
    private final AtomicLong time = new AtomicLong();
    private final Bucket settings = new Bucket(2, 2);
    private final MemoryLimiter limiter = new MemoryLimiter(settings, time::get);

    @Test
    void partialRefillSurvivesRejectionsAndIdleRefillIsCapped() {
        assertEquals(1, limiter.acquire("a").remaining());
        assertEquals(0, limiter.acquire("a").remaining());
        assertEquals(500, limiter.acquire("a").retryMillis());
        time.set(499);
        assertEquals(1, limiter.acquire("a").retryMillis());
        time.set(500);
        assertTrue(limiter.acquire("a").allowed());
        time.set(10000);
        assertEquals(1, limiter.acquire("a").remaining());
    }

    @Test
    void localInstancesEachGrantTheFullLimit() {
        var second = new MemoryLimiter(settings, time::get);
        long accepted = IntStream.range(0, 100).parallel()
                .filter(i -> (i % 2 == 0 ? limiter : second).acquire("a").allowed()).count();
        assertEquals(4, accepted);
        assertTrue(limiter.acquire("b").allowed());
    }

    @Test
    void rejectsInvalidSettings() {
        assertThrows(IllegalArgumentException.class, () -> new Bucket(0, 2));
        assertThrows(IllegalArgumentException.class, () -> new Bucket(1, -1));
    }
}
