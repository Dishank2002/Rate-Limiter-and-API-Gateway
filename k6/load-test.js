/**
 * Load Test — ramp to 50 VUs, hold 2 min, ramp down
 *
 * Purpose: validate system behavior and latency under sustained
 * concurrent load. With /api/v1/search capped at 10 req/60 s per IP,
 * 50 VUs sharing one IP will produce a high throttle rate — that is
 * expected and correct. The key assertion is that ALL responses
 * (200 AND 429) complete in under 50 ms p95, proving Redis Lua
 * execution is fast and the JVM is not queuing requests.
 *
 * Run: k6 run k6/load-test.js
 */
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

const throttleRate     = new Rate('throttle_rate');
const allowedDuration  = new Trend('allowed_request_duration', true);
const throttledDuration = new Trend('throttled_request_duration', true);

export const options = {
    stages: [
        { duration: '30s', target: 50 },  // ramp up
        { duration: '2m',  target: 50 },  // steady load
        { duration: '20s', target: 0  },  // ramp down
    ],
    thresholds: {
        // p95 of every response (allowed + throttled) must be under 50ms.
        // Both go through the filter → Redis → response, so both are fast.
        http_req_duration: ['p(95)<50'],

        // Network failures and 5xx errors must be near-zero.
        // 429 is NOT a failure — it is correct behavior.
        http_req_failed: ['rate<0.01'],

        // Every response must be 200 or 429 — the checks() rate must be 100%.
        checks: ['rate==1.0'],
    },
};

export default function () {
    const start = Date.now();
    // Mark 200 and 429 as expected so http_req_failed only captures true errors (5xx, network)
    const res = http.get('http://localhost:8080/api/v1/search?q=load', {
        responseCallback: http.expectedStatuses(200, 429),
    });
    const duration = Date.now() - start;

    check(res, {
        'status 200 or 429': (r) => r.status === 200 || r.status === 429,
    });

    if (res.status === 200) {
        throttleRate.add(0);
        allowedDuration.add(duration);
    } else if (res.status === 429) {
        throttleRate.add(1);
        throttledDuration.add(duration);
    }

    // No sleep: we want maximum pressure to expose latency under load.
}
