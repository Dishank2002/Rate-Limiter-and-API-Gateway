package com.gateway.identity;

import com.gateway.config.RateLimiterProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

@Component
public class IpIdentityExtractor implements IdentityExtractor {

    @Override
    public String extract(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            // X-Forwarded-For may be a comma-separated chain: "client, proxy1, proxy2"
            // The leftmost value is the original client IP
            return "ip:" + xff.split(",")[0].trim();
        }
        return "ip:" + request.getRemoteAddr();
    }

    @Override
    public RateLimiterProperties.IdentityType supports() {
        return RateLimiterProperties.IdentityType.IP;
    }
}
