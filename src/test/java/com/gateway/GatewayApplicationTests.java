package com.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// Requires Redis running on localhost:6379 (start with: docker run -p 6379:6379 redis:7-alpine)
// In CI, replace with a Redis service container or Testcontainers (requires Docker API >= 1.44)
@SpringBootTest
class GatewayApplicationTests {

    @Test
    void contextLoads() {
    }
}
