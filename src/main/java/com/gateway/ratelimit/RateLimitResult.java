package com.gateway.ratelimit;

public record RateLimitResult(
        boolean allowed,
        int remaining,
        long retryAfterMs,
        long resetAtMs
) {

    public static RateLimitResult allowed(int remaining, long resetAtMs) {
        return new RateLimitResult(true, remaining, 0, resetAtMs);
    }

    public static RateLimitResult throttled(long retryAfterMs, long resetAtMs) {
        return new RateLimitResult(false, 0, retryAfterMs, resetAtMs);
    }
}
