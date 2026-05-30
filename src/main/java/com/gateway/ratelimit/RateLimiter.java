package com.gateway.ratelimit;

import com.gateway.config.RateLimiterProperties;

public interface RateLimiter {

    RateLimitResult tryAcquire(String key, RateLimiterProperties.RouteConfig config);

    RateLimiterProperties.Algorithm algorithm();
}
