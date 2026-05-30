package com.gateway.redis;

import com.gateway.ratelimit.RateLimitResult;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RedisRateLimitStore {

    private final RedisTemplate<String, String> redisTemplate;
    // DefaultRedisScript must use raw List because Java class literals cannot carry
    // generic parameters (List<Long>.class is not valid Java). Suppression is confined here.
    private final DefaultRedisScript<List<Long>> tokenBucketScript;

    public RedisRateLimitStore(RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.tokenBucketScript = loadScript("scripts/token_bucket.lua");
    }

    public RateLimitResult tryAcquireTokenBucket(String key, int capacity, int windowSeconds) {
        double refillPerSecond = (double) capacity / windowSeconds;
        long nowMs = System.currentTimeMillis();
        int ttlSeconds = windowSeconds * 2;

        List<Long> result = redisTemplate.execute(
                tokenBucketScript,
                List.of(key),
                String.valueOf(capacity),
                String.valueOf(refillPerSecond),
                String.valueOf(nowMs),
                String.valueOf(ttlSeconds)
        );

        boolean allowed = result.get(0) == 1L;
        int remaining = result.get(1).intValue();
        long retryAfterMs = result.get(2);
        long resetAtMs = nowMs + (windowSeconds * 1000L);

        return allowed
                ? RateLimitResult.allowed(remaining, resetAtMs)
                : RateLimitResult.throttled(retryAfterMs, resetAtMs);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private DefaultRedisScript<List<Long>> loadScript(String classpathLocation) {
        DefaultRedisScript script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(classpathLocation));
        script.setResultType(List.class);
        return script;
    }
}
