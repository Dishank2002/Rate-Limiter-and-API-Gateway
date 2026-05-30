package com.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "rate-limiter")
public class RateLimiterProperties {

    private List<RouteConfig> routes = new ArrayList<>();

    public List<RouteConfig> getRoutes() {
        return routes;
    }

    public void setRoutes(List<RouteConfig> routes) {
        this.routes = routes;
    }

    public static class RouteConfig {
        private String path;
        private Algorithm algorithm;
        private int limit;
        private int windowSeconds;
        private IdentityType identity;

        public String getPath() { return path; }
        public void setPath(String path) { this.path = path; }

        public Algorithm getAlgorithm() { return algorithm; }
        public void setAlgorithm(Algorithm algorithm) { this.algorithm = algorithm; }

        public int getLimit() { return limit; }
        public void setLimit(int limit) { this.limit = limit; }

        public int getWindowSeconds() { return windowSeconds; }
        public void setWindowSeconds(int windowSeconds) { this.windowSeconds = windowSeconds; }

        public IdentityType getIdentity() { return identity; }
        public void setIdentity(IdentityType identity) { this.identity = identity; }
    }

    public enum Algorithm {
        TOKEN_BUCKET,
        SLIDING_WINDOW
    }

    public enum IdentityType {
        IP,
        USER
    }
}
