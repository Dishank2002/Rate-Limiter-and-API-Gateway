package com.gateway.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class RateLimitMetrics {

    private final MeterRegistry registry;

    public RateLimitMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordAllowed(String route, String algorithm) {
        Counter.builder("ratelimit.requests.allowed")
                .description("Requests permitted by the rate limiter")
                .tag("route",     sanitize(route))
                .tag("algorithm", algorithm)
                .register(registry)
                .increment();
    }

    public void recordThrottled(String route, String algorithm) {
        Counter.builder("ratelimit.requests.throttled")
                .description("Requests denied by the rate limiter (HTTP 429)")
                .tag("route",     sanitize(route))
                .tag("algorithm", algorithm)
                .register(registry)
                .increment();
    }

    // Prometheus label values must not contain characters like { } \ newline
    // Replace the wildcard ** so "/api/**" becomes a valid label
    private String sanitize(String route) {
        return route.replace("**", "wildcard");
    }
}
