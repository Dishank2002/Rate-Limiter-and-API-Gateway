package com.gateway.ratelimit;

import com.gateway.config.RateLimiterProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.Optional;

@Component
public class RateLimiterResolver {

    private final RateLimiterProperties properties;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public RateLimiterResolver(RateLimiterProperties properties) {
        this.properties = properties;
    }

    public Optional<RateLimiterProperties.RouteConfig> resolve(String requestPath) {
        return properties.getRoutes().stream()
                .filter(route -> pathMatcher.match(route.getPath(), requestPath))
                .findFirst();
    }
}
