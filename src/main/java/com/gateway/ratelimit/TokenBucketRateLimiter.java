package com.gateway.ratelimit;

import com.gateway.config.RateLimiterProperties;
import com.gateway.redis.RedisRateLimitStore;
import org.springframework.stereotype.Component;

@Component
public class TokenBucketRateLimiter implements RateLimiter {

    private final RedisRateLimitStore store;

    public TokenBucketRateLimiter(RedisRateLimitStore store) {
        this.store = store;
    }

    @Override
    public RateLimitResult tryAcquire(String key, RateLimiterProperties.RouteConfig config) {
        return store.tryAcquireTokenBucket(key, config.getLimit(), config.getWindowSeconds());
    }

    @Override
    public RateLimiterProperties.Algorithm algorithm() {
        return RateLimiterProperties.Algorithm.TOKEN_BUCKET;
    }
}
