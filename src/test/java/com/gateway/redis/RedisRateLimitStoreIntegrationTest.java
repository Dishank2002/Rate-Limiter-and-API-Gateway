package com.gateway.redis;

import com.gateway.ratelimit.RateLimitResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

// Requires Redis running on localhost:6379 (start with: docker run -p 6379:6379 redis:7-alpine)
// In CI, replace with a Redis service container or Testcontainers (requires Docker API >= 1.44)
@SpringBootTest
class RedisRateLimitStoreIntegrationTest {

    @Autowired
    private RedisRateLimitStore store;

    // Unique key per test — no shared state, no setup/teardown needed
    private String key(String label) {
        return "test:tb:" + label + ":" + System.nanoTime();
    }

    @Test
    void firstRequestIsAllowed() {
        RateLimitResult result = store.tryAcquireTokenBucket(key("first"), 5, 60);

        assertTrue(result.allowed());
        assertEquals(4, result.remaining()); // started full (5), consumed 1
    }

    @Test
    void requestsUpToCapacityAreAllowed() {
        String k = key("capacity");

        for (int i = 0; i < 5; i++) {
            RateLimitResult result = store.tryAcquireTokenBucket(k, 5, 60);
            assertTrue(result.allowed(), "Request " + (i + 1) + " should be allowed");
        }
    }

    @Test
    void requestBeyondCapacityIsDenied() {
        String k = key("deny");

        for (int i = 0; i < 5; i++) {
            store.tryAcquireTokenBucket(k, 5, 60);
        }

        RateLimitResult result = store.tryAcquireTokenBucket(k, 5, 60);

        assertFalse(result.allowed());
        assertTrue(result.retryAfterMs() > 0, "Should tell caller when to retry");
    }

    @Test
    void remainingDecrementsWithEachRequest() {
        String k = key("decrement");

        RateLimitResult first  = store.tryAcquireTokenBucket(k, 5, 60);
        RateLimitResult second = store.tryAcquireTokenBucket(k, 5, 60);
        RateLimitResult third  = store.tryAcquireTokenBucket(k, 5, 60);

        assertEquals(4, first.remaining());
        assertEquals(3, second.remaining());
        assertEquals(2, third.remaining());
    }

    @Test
    void tokensRefillAfterWaiting() throws InterruptedException {
        String k = key("refill");
        // capacity=1, window=1s → refill rate = 1 token/sec
        store.tryAcquireTokenBucket(k, 1, 1); // consume the only token

        assertFalse(store.tryAcquireTokenBucket(k, 1, 1).allowed());

        Thread.sleep(1200); // wait slightly longer than 1s for the token to refill

        assertTrue(store.tryAcquireTokenBucket(k, 1, 1).allowed(),
                "Token should have refilled after 1 second");
    }
}
