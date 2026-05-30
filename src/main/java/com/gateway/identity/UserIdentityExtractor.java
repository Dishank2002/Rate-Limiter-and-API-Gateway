package com.gateway.identity;

import com.gateway.config.RateLimiterProperties;
import jakarta.servlet.http.HttpServletRequest;

// To be implemented on Day 4 — reads X-User-Id header, falls back to IP when absent
public class UserIdentityExtractor implements IdentityExtractor {

    @Override
    public String extract(HttpServletRequest request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public RateLimiterProperties.IdentityType supports() {
        return RateLimiterProperties.IdentityType.USER;
    }
}
