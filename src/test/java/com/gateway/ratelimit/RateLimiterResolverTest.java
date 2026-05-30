package com.gateway.ratelimit;

import com.gateway.config.RateLimiterProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterResolverTest {

    private RateLimiterResolver resolver;

    @BeforeEach
    void setup() {
        RateLimiterProperties props = new RateLimiterProperties();

        RateLimiterProperties.RouteConfig search = new RateLimiterProperties.RouteConfig();
        search.setPath("/api/v1/search");
        search.setAlgorithm(RateLimiterProperties.Algorithm.TOKEN_BUCKET);
        search.setLimit(10);
        search.setWindowSeconds(60);
        search.setIdentity(RateLimiterProperties.IdentityType.IP);

        RateLimiterProperties.RouteConfig orders = new RateLimiterProperties.RouteConfig();
        orders.setPath("/api/v1/orders");
        orders.setAlgorithm(RateLimiterProperties.Algorithm.SLIDING_WINDOW);
        orders.setLimit(100);
        orders.setWindowSeconds(60);
        orders.setIdentity(RateLimiterProperties.IdentityType.USER);

        RateLimiterProperties.RouteConfig catchAll = new RateLimiterProperties.RouteConfig();
        catchAll.setPath("/api/**");
        catchAll.setAlgorithm(RateLimiterProperties.Algorithm.TOKEN_BUCKET);
        catchAll.setLimit(50);
        catchAll.setWindowSeconds(60);
        catchAll.setIdentity(RateLimiterProperties.IdentityType.IP);

        props.setRoutes(List.of(search, orders, catchAll));
        resolver = new RateLimiterResolver(props);
    }

    @Test
    void exactPathMatchesSpecificRule() {
        Optional<RateLimiterProperties.RouteConfig> result = resolver.resolve("/api/v1/search");
        assertTrue(result.isPresent());
        assertEquals(10, result.get().getLimit());
        assertEquals(RateLimiterProperties.Algorithm.TOKEN_BUCKET, result.get().getAlgorithm());
    }

    @Test
    void exactPathMatchesOrdersRule() {
        Optional<RateLimiterProperties.RouteConfig> result = resolver.resolve("/api/v1/orders");
        assertTrue(result.isPresent());
        assertEquals(100, result.get().getLimit());
        assertEquals(RateLimiterProperties.Algorithm.SLIDING_WINDOW, result.get().getAlgorithm());
    }

    @Test
    void unknownApiPathFallsToCatchAll() {
        Optional<RateLimiterProperties.RouteConfig> result = resolver.resolve("/api/v1/products");
        assertTrue(result.isPresent());
        assertEquals(50, result.get().getLimit());
    }

    @Test
    void deepNestedPathFallsToCatchAll() {
        Optional<RateLimiterProperties.RouteConfig> result = resolver.resolve("/api/v1/deep/nested/path");
        assertTrue(result.isPresent());
        assertEquals(50, result.get().getLimit());
    }

    @Test
    void nonApiPathReturnsEmpty() {
        Optional<RateLimiterProperties.RouteConfig> result = resolver.resolve("/health");
        assertTrue(result.isEmpty());
    }

    @Test
    void specificRuleWinsOverCatchAll() {
        // /api/v1/search has limit 10; if catch-all fired first it would be 50
        Optional<RateLimiterProperties.RouteConfig> result = resolver.resolve("/api/v1/search");
        assertTrue(result.isPresent());
        assertNotEquals(50, result.get().getLimit(), "catch-all must not shadow specific rules");
        assertEquals(10, result.get().getLimit());
    }
}
