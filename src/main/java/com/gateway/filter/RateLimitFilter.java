package com.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gateway.config.RateLimiterProperties;
import com.gateway.identity.IpIdentityExtractor;
import com.gateway.metrics.RateLimitMetrics;
import com.gateway.ratelimit.RateLimitResult;
import com.gateway.ratelimit.RateLimiter;
import com.gateway.ratelimit.RateLimiterResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
@Order(1) // run before all other filters
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiterResolver resolver;
    private final Map<RateLimiterProperties.Algorithm, RateLimiter> limiters;
    private final IpIdentityExtractor ipExtractor;
    private final ObjectMapper objectMapper;
    private final RateLimitMetrics metrics;

    public RateLimitFilter(RateLimiterResolver resolver,
                           List<RateLimiter> limiters,
                           IpIdentityExtractor ipExtractor,
                           ObjectMapper objectMapper,
                           RateLimitMetrics metrics) {
        this.resolver = resolver;
        this.limiters = limiters.stream()
                .collect(Collectors.toMap(RateLimiter::algorithm, l -> l));
        this.ipExtractor = ipExtractor;
        this.objectMapper = objectMapper;
        this.metrics = metrics;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        String path = request.getRequestURI();
        Optional<RateLimiterProperties.RouteConfig> maybeConfig = resolver.resolve(path);

        // No matching route rule → pass through without limiting
        if (maybeConfig.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        RateLimiterProperties.RouteConfig config = maybeConfig.get();
        String identity = ipExtractor.extract(request);

        // Key uses the route pattern, not the raw path, so all paths matching
        // /api/** share one bucket rather than getting individual buckets
        String key = buildKey(config, identity);

        RateLimiter limiter = limiters.get(config.getAlgorithm());
        RateLimitResult result = limiter.tryAcquire(key, config);

        response.setHeader("X-RateLimit-Limit",     String.valueOf(config.getLimit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.remaining()));
        response.setHeader("X-RateLimit-Reset",     String.valueOf(result.resetAtMs() / 1000));

        String algo = config.getAlgorithm().name().toLowerCase();

        if (result.allowed()) {
            metrics.recordAllowed(config.getPath(), algo);
            chain.doFilter(request, response);
        } else {
            metrics.recordThrottled(config.getPath(), algo);
            long retryAfterSec = (result.retryAfterMs() + 999) / 1000; // ceil to whole seconds

            response.setStatus(429);
            response.setHeader("Retry-After",  String.valueOf(retryAfterSec));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("error",        "rate_limit_exceeded");
            body.put("message",      "Too many requests. Retry after " + retryAfterSec + "s.");
            body.put("retryAfterMs", result.retryAfterMs());

            response.getWriter().write(objectMapper.writeValueAsString(body));
        }
    }

    private String buildKey(RateLimiterProperties.RouteConfig config, String identity) {
        String algo = config.getAlgorithm() == RateLimiterProperties.Algorithm.TOKEN_BUCKET
                ? "tb" : "sw";
        return "rl:" + algo + ":" + identity + ":" + config.getPath();
    }
}
