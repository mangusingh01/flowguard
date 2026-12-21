package dev.flowguard;

import java.util.List;
import java.util.Objects;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

@Component
record RedisLimiter(StringRedisTemplate redis, Bucket bucket) implements RateLimiter {
    private static final RedisScript<List> SCRIPT =
            RedisScript.of(new ClassPathResource("bucket.lua"), List.class);

    public Decision acquire(String client) {
        var result = Objects.requireNonNull(redis.execute(SCRIPT, List.of("flowguard:products:" + client),
                String.valueOf(bucket.capacity()), String.valueOf(bucket.refillPerSecond())));
        return new Decision((Long) result.get(0), (Long) result.get(1));
    }
}
