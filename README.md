# Distributed API Gateway and Rate Limiter

A production-pattern API gateway built with **Spring Boot 3**, **Redis 7**, and **Micrometer/Prometheus**. Implements a Token Bucket rate limiter using atomic Lua scripts, a servlet filter chain, and per-route configuration — all observable via Prometheus metrics.

---

## Architecture

```
HTTP Client
     │
     ▼
┌────────────────────────────────────────────────────────┐
│                  Spring Boot API Gateway               │
│                                                        │
│  ┌─────────────────────────────────────────────────┐   │
│  │  RateLimitFilter  (@Order(1) OncePerRequestFilter)│  │
│  │                                                 │   │
│  │  1. RateLimiterResolver ─── AntPathMatcher      │   │
│  │     resolves request path → RouteConfig         │   │
│  │                                                 │   │
│  │  2. IpIdentityExtractor                         │   │
│  │     X-Forwarded-For → "ip:x.x.x.x"              │   │
│  │                                                 │   │
│  │  3. TokenBucketRateLimiter                      │   │
│  │     key: rl:tb:ip:<x.x.x.x>:<route-pattern>    │   │
│  │                                                 │   │
│  │  4. Decision                                    │   │
│  │     allowed → X-RateLimit-* headers + chain     │   │
│  │     denied  → 429 + Retry-After JSON body       │   │
│  └─────────────────────────────────────────────────┘   │
│                         │                              │
│                         ▼                              │
│  ┌──────────────┐   ┌───────────────────────────────┐  │
│  │  Controllers │   │  RateLimitMetrics (Micrometer) │  │
│  │  /api/v1/    │   │  ratelimit.requests.allowed    │  │
│  │  /status     │   │  ratelimit.requests.throttled  │  │
│  └──────────────┘   └───────────────────────────────┘  │
└────────────────────────────────────────────────────────┘
                         │
              ┌──────────┘
              ▼
         Redis 7
  Hash: rl:tb:<identity>:<route>
  Fields: tokens (float), last_refill (epoch ms)
  Atomic: token_bucket.lua (single Lua transaction)
```

### Token Bucket — Lazy Refill Algorithm

```
On each request:
  elapsed_sec = (now_ms - last_refill_ms) / 1000
  tokens = min(capacity, stored_tokens + elapsed_sec × refill_rate)

  if tokens >= 1:
    tokens -= 1
    HMSET + EXPIRE → allow request
  else:
    wait_ms = ceil((1 - tokens) / refill_rate × 1000)
    return 429 + Retry-After: wait_ms
```

No background threads. No polling. Redis does the refill math at request time via a Lua script that executes atomically — solving the read-modify-write race condition that would appear with a naive Java approach.

---

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Runtime | Java 21 (records, text blocks) |
| Framework | Spring Boot 3.3.5 (embedded Tomcat, graceful shutdown) |
| Rate-limit state | Redis 7 (Hash, Lua scripts, TTL) |
| Metrics | Micrometer + Prometheus registry |
| Observability | Spring Actuator (`/actuator/health`, `/actuator/prometheus`) |
| Containerization | Docker, Docker Compose (multi-stage build) |
| Load testing | K6 v2 |

---

## Route Configuration (`routes.yml`)

```yaml
rate-limiter:
  routes:
    - path: /api/v1/search       # 10 req/60s per IP (strict: search is expensive)
      algorithm: token_bucket
      limit: 10
      window-seconds: 60
      identity: ip

    - path: /api/v1/orders       # 100 req/60s per user
      algorithm: sliding_window
      limit: 100
      window-seconds: 60
      identity: user

    - path: /api/**              # 50 req/60s catch-all
      algorithm: token_bucket
      limit: 50
      window-seconds: 60
      identity: ip
```

Routes are matched with `AntPathMatcher` in order — first match wins. Specific rules (exact paths) must appear before wildcard rules.

---

## How to Run

### Prerequisites

- Java 21
- Maven 3.9+
- Docker (or Colima on macOS)

### Local Development (app + external Redis)

```bash
# Start Redis
docker run -d --name redis -p 6379:6379 redis:7-alpine

# Start the gateway
mvn spring-boot:run
```

Endpoints:
- `GET http://localhost:8080/api/v1/search?q=test`
- `GET http://localhost:8080/status`
- `GET http://localhost:8080/actuator/health`
- `GET http://localhost:8080/actuator/prometheus`

### Docker Compose (full stack)

```bash
docker compose up --build
```

The gateway waits for Redis to pass its health check before starting.

---

## Running Tests

```bash
# Unit + integration tests (requires Redis on localhost:6379)
mvn test
```

Test coverage:
- `RateLimiterResolverTest` — 6 pure unit tests, no Spring context, no Redis
- `RedisRateLimitStoreIntegrationTest` — 5 integration tests against a live Redis instance
- `GatewayApplicationTests` — Spring context load test

### Running K6 Load Tests

```bash
# Start the gateway first (see above), then:

# 1. Smoke test — 1 VU, 60s, validates 200/429 flow and rate-limit headers
k6 run k6/smoke-test.js

# 2. Load test — 50 VUs, 2.5 min, validates p95 latency < 50ms
k6 run k6/load-test.js

# 3. Spike test — 200 VUs, 15s burst, validates zero 5xx under thundering herd
k6 run k6/spike-test.js
```

---

## Performance Results (local MacBook, Colima/Docker Redis)

| Test | VUs | Duration | Throughput | p95 latency | p99 latency | 5xx errors |
|------|-----|----------|-----------|-------------|-------------|------------|
| Smoke | 1 | 60s | 9.7 req/s | 4.95ms | — | 0 |
| Load | 50 | 2m50s | **15,726 req/s** | **4.4ms** | — | 0 |
| Spike | 200 | 15s | **16,016 req/s** | 22.35ms | **28.77ms** | **0** |

All K6 thresholds passed. The gateway enforced rate limits at 99.99% accuracy under 50 VUs of sustained load.

---

## Key Design Decisions

**1. Atomic Lua scripts over Java read-modify-write**

The naive approach reads tokens from Redis, computes the refill in Java, then writes back. Under concurrency, two threads can read the same token count simultaneously, both see "1 token remaining," both allow the request, and the bucket becomes inconsistent. The Lua script runs as a single Redis command — atomically — eliminating this race. Every token bucket operation is one round trip.

**2. Route key uses the pattern, not the raw URI**

The Redis key is `rl:tb:ip:<client>:/api/**` rather than `rl:tb:ip:<client>:/api/v1/some/nested/path`. All requests matching a route pattern share one token bucket — which is the semantics you want. Using the raw URI would create per-URL buckets that never throttle collectively.

**3. Lazy refill instead of a background thread**

A refill thread wakes up every N seconds and tops up all buckets. This has problems: it needs to know every active key, it introduces a scheduler dependency, and a Redis restart loses state. Lazy refill computes elapsed time at request time and adds fractional tokens. No thread, no scheduler, naturally handles partial refills.

**4. Micrometer, not raw Prometheus client**

Using `io.micrometer.core.instrument.Counter` means the same code exports to Datadog, CloudWatch, or StatsD by swapping a dependency. The `application` tag on every metric (set via `management.metrics.tags.application`) means these metrics are immediately useful in a multi-service Prometheus/Grafana setup without code changes.

---

## Observability

After running load tests, query Prometheus metrics directly:

```bash
# All metrics
curl http://localhost:8080/actuator/prometheus | grep ratelimit

# Expected output:
ratelimit_requests_allowed_total{algorithm="token_bucket",application="api-gateway",route="/api/v1/search"} 29.0
ratelimit_requests_throttled_total{algorithm="token_bucket",application="api-gateway",route="/api/v1/search"} 541.0
```

Prometheus query to compute live throttle rate (useful in Grafana dashboards):
```promql
rate(ratelimit_requests_throttled_total[1m])
/
(rate(ratelimit_requests_allowed_total[1m]) + rate(ratelimit_requests_throttled_total[1m]))
```

---

## Project Structure

```
src/main/java/com/gateway/
├── GatewayApplication.java          # @SpringBootApplication entry point
├── config/
│   ├── RateLimiterProperties.java   # @ConfigurationProperties for routes.yml
│   └── RedisConfig.java             # RedisTemplate with String serializers
├── filter/
│   └── RateLimitFilter.java         # OncePerRequestFilter @Order(1)
├── ratelimit/
│   ├── RateLimiter.java             # interface: tryAcquire() + algorithm()
│   ├── RateLimiterResolver.java     # AntPathMatcher route lookup
│   └── TokenBucketRateLimiter.java  # Strategy pattern implementation
├── identity/
│   └── IpIdentityExtractor.java     # X-Forwarded-For → "ip:x.x.x.x"
├── redis/
│   └── RedisRateLimitStore.java     # Executes token_bucket.lua
├── metrics/
│   └── RateLimitMetrics.java        # Micrometer counter wrapper
└── controller/
    ├── ApiController.java           # /api/v1/search, /api/v1/orders
    └── StatusController.java        # /status
```

---

## Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `REDIS_HOST` | `localhost` | Redis hostname |
| `REDIS_PORT` | `6379` | Redis port |
| `SERVER_PORT` | `8080` | Gateway HTTP port |
