package com.gateway.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class ApiController {

    @GetMapping("/api/v1/search")
    public ResponseEntity<Map<String, Object>> search(
            @RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok(Map.of(
                "query",   q,
                "results", List.of("result-a", "result-b", "result-c")
        ));
    }

    @GetMapping("/api/v1/orders")
    public ResponseEntity<Map<String, Object>> orders() {
        return ResponseEntity.ok(Map.of("orders", List.of()));
    }
}
