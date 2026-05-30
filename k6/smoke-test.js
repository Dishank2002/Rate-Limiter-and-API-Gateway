/**
 * Smoke Test — 1 VU, 60 seconds
 *
 * Purpose: verify the happy-path and the first 429 appear within the
 * configured limit. /api/v1/search is capped at 10 req/60 s per IP.
 * One VU hits it repeatedly; the first 10 should be 200, the rest 429.
 *
 * Run: k6 run k6/smoke-test.js
 */
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const allowed429 = new Counter('throttled_responses');
const allowed200 = new Counter('allowed_responses');

export const options = {
    vus: 1,
    duration: '60s',
    thresholds: {
        // At least one 429 must have occurred (proves throttling is live)
        throttled_responses: ['count>0'],
        // At least one 200 must have occurred (proves the happy path works)
        allowed_responses: ['count>0'],
        // Check pass rate must be 100% — every response is either 200 or 429
        checks: ['rate==1.0'],
    },
};

export default function () {
    const res = http.get('http://localhost:8080/api/v1/search?q=smoke');

    // Every response must be 200 or 429 — no 5xx, no network errors
    check(res, {
        'status is 200 or 429': (r) => r.status === 200 || r.status === 429,
        'X-RateLimit-Limit header present': (r) => r.headers['X-Ratelimit-Limit'] !== undefined,
        'X-RateLimit-Remaining header present': (r) => r.headers['X-Ratelimit-Remaining'] !== undefined,
    });

    if (res.status === 200) {
        allowed200.add(1);
    } else if (res.status === 429) {
        allowed429.add(1);
        // On 429, the Retry-After header must be present
        check(res, {
            'Retry-After header on 429': (r) => r.headers['Retry-After'] !== undefined,
            'response body has error field': (r) => {
                const body = JSON.parse(r.body);
                return body.error === 'rate_limit_exceeded';
            },
        });
    }

    sleep(0.1); // 100ms between requests so we can see the 429 threshold kick in
}
