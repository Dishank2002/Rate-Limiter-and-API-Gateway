package com.gateway.identity;

import com.gateway.config.RateLimiterProperties;
import jakarta.servlet.http.HttpServletRequest;

public interface IdentityExtractor {

    String extract(HttpServletRequest request);

    RateLimiterProperties.IdentityType supports();
}
