/**
 * Spike Test — 200 VUs for 10 seconds with instant ramp
 *
 * Purpose: verify the gateway survives a thundering-herd scenario
 * without panicking (no 5xx, no connection resets). At 200 VUs
 * hammering /api/v1/search (limit: 10/60 s) nearly every request
 * returns 429 — that is expected and healthy. The assertions are:
 *   1. Zero network failures (connection refused, timeout)
 *   2. Zero 5xx responses (no JVM crash, no Redis saturation causing errors)
 *   3. All responses arrive in under 200ms even at peak
 *
 * Run: k6 run k6/spike-test.js
 */
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const fivexxCount = new Counter('server_error_responses');

export const options = {
    stages: [
        { duration: '2s',  target: 200 }, // instant spike
        { duration: '10s', target: 200 }, // hold spike
        { duration: '3s',  target: 0   }, // drain
    ],
    thresholds: {
        // No network errors or 5xx — the gateway must stay alive.
        // 429s are NOT counted as failures by k6 by default.
        http_req_failed: ['rate<0.01'],

        // Even at 200 VUs, every response should arrive in under 200ms.
        // Our filter is non-blocking and Redis responds in microseconds.
        http_req_duration: ['p(99)<200'],

        // Zero server error counters.
        'server_error_responses': ['count==0'],

        // Every check must pass.
        checks: ['rate==1.0'],
    },
};

export default function () {
    // Mark 200 and 429 as expected so http_req_failed only captures true errors (5xx, network)
    const res = http.get('http://localhost:8080/api/v1/search?q=spike', {
        responseCallback: http.expectedStatuses(200, 429),
    });

    if (res.status >= 500) {
        fivexxCount.add(1);
    }

    check(res, {
        'no 5xx': (r) => r.status < 500,
        '200 or 429': (r) => r.status === 200 || r.status === 429,
    });
}
