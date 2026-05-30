package com.gateway.controller;

import com.gateway.config.RateLimiterProperties;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/status")
public class StatusController {

    private final RateLimiterProperties properties;

    public StatusController(RateLimiterProperties properties) {
        this.properties = properties;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> status() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "api-gateway");
        body.put("timestamp", Instant.now().toString());
        body.put("configuredRoutes", properties.getRoutes().size());
        return ResponseEntity.ok(body);
    }
}
