import http from 'k6/http';
import { check } from 'k6';
import { Rate, Trend } from 'k6/metrics';

/**
 * S5-06 — Load test availability (public).
 *
 * Mục tiêu: 100 RPS, p95 < 300ms, error rate < 0.1%.
 *
 * Chạy:
 *   k6 run -e BASE_URL=http://localhost:8080 -e SERVICE_IDS=1,2 \
 *          -e RPS=100 -e DURATION=2m perf/k6/availability.js
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SERVICE_IDS = (__ENV.SERVICE_IDS || '1').split(',').map((id) => id.trim());

const availabilityDuration = new Trend('availability_duration', true);
const availabilityFailures = new Rate('availability_failures');

export const options = {
  scenarios: {
    availability: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RPS || 100),
      timeUnit: '1s',
      duration: __ENV.DURATION || '2m',
      preAllocatedVUs: Number(__ENV.PRE_VUS || 50),
      maxVUs: Number(__ENV.MAX_VUS || 300),
    },
  },
  thresholds: {
    availability_duration: ['p(95)<300'],
    availability_failures: ['rate<0.001'],
  },
};

function isoDate(daysFromNow) {
  const date = new Date();
  date.setDate(date.getDate() + daysFromNow);
  return date.toISOString().slice(0, 10);
}

export default function () {
  const date = isoDate(1 + Math.floor(Math.random() * 12));
  const url = `${BASE_URL}/availability?date=${date}&serviceIds=${SERVICE_IDS.join(',')}`;

  const res = http.get(url, { tags: { endpoint: 'availability' } });
  availabilityDuration.add(res.timings.duration);

  const ok = check(res, {
    'status is 200': (r) => r.status === 200,
    'envelope code is 200': (r) => {
      try {
        return r.json('code') === 200;
      } catch (e) {
        return false;
      }
    },
    'has timezone': (r) => {
      try {
        return !!r.json('data.timezone');
      } catch (e) {
        return false;
      }
    },
  });
  availabilityFailures.add(!ok);
}
