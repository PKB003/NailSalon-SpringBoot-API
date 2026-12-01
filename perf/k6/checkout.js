import http from 'k6/http';
import { check, fail } from 'k6';
import { Rate, Trend } from 'k6/metrics';

/**
 * S5-06 — Load test checkout POS.
 *
 * Mỗi iteration: tạo 1 booking qua API rồi checkout booking đó (mỗi booking chỉ
 * được checkout 1 lần — invoice idempotent theo booking).
 *
 * Mục tiêu: 30 RPS checkout, p95 < 500ms, error rate < 0.1%.
 *
 * Chạy:
 *   k6 run -e BASE_URL=http://localhost:8080 -e ADMIN_PASSWORD='<ADMIN_PASSWORD>' \
 *          -e SERVICE_ID=1 -e RPS=30 -e DURATION=2m perf/k6/checkout.js
 */

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const ADMIN_EMAIL = __ENV.ADMIN_EMAIL || 'admin@gmail.com';
const SERVICE_ID = Number(__ENV.SERVICE_ID || 1);
const GROSS = Number(__ENV.GROSS || 35);

const checkoutDuration = new Trend('checkout_duration', true);
const checkoutFailures = new Rate('checkout_failures');
const bookingFailures = new Rate('booking_failures');

export const options = {
  scenarios: {
    checkout: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RPS || 30),
      timeUnit: '1s',
      duration: __ENV.DURATION || '2m',
      preAllocatedVUs: Number(__ENV.PRE_VUS || 20),
      maxVUs: Number(__ENV.MAX_VUS || 150),
    },
  },
  thresholds: {
    checkout_duration: ['p(95)<500'],
    checkout_failures: ['rate<0.001'],
    booking_failures: ['rate<0.01'],
  },
};

export function setup() {
  const password = __ENV.ADMIN_PASSWORD;
  if (!password) {
    fail('Thiếu -e ADMIN_PASSWORD=<mật khẩu admin>');
  }
  const res = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({ emailOrPhone: ADMIN_EMAIL, password }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  if (res.status !== 200) {
    fail(`Login thất bại: HTTP ${res.status} ${res.body}`);
  }
  return { token: res.json('data.token') };
}

function isoDate(daysFromNow) {
  const date = new Date();
  date.setDate(date.getDate() + daysFromNow);
  return date.toISOString().slice(0, 10);
}

function randomTime() {
  const startHour = 9;
  const slots = 18; // 09:00 .. 17:30, bước 30'
  const index = Math.floor(Math.random() * slots);
  const hour = startHour + Math.floor(index / 2);
  const minute = index % 2 === 0 ? '00' : '30';
  return `${String(hour).padStart(2, '0')}:${minute}`;
}

export default function (data) {
  const authHeaders = {
    'Content-Type': 'application/json',
    Authorization: `Bearer ${data.token}`,
  };

  const date = isoDate(1 + Math.floor(Math.random() * 12));
  const time = randomTime();
  const unique = `${__VU}-${__ITER}-${Date.now()}`;

  const bookingRes = http.post(
    `${BASE_URL}/bookings`,
    JSON.stringify({
      name: `Load Test ${unique}`,
      phone: `0151${String(Math.floor(Math.random() * 100000000)).padStart(8, '0')}`,
      email: `load.${unique}@test.de`,
      serviceId: SERVICE_ID,
      date,
      time,
    }),
    { headers: { 'Content-Type': 'application/json' }, tags: { endpoint: 'create-booking' } },
  );

  const bookingOk = bookingRes.status === 200 || bookingRes.status === 201;
  bookingFailures.add(!bookingOk);
  if (!bookingOk) {
    // Slot full/trùng giờ là nhiễu hợp lệ của load test — bỏ qua iteration.
    return;
  }

  const bookingId = bookingRes.json('data.id');
  const checkoutRes = http.post(
    `${BASE_URL}/invoices/checkout`,
    JSON.stringify({
      bookingId,
      serviceDate: date,
      items: [{ description: 'Load test service', unitPriceGross: GROSS, quantity: 1 }],
      payments: [{ method: 'CARD', amount: GROSS }],
    }),
    { headers: authHeaders, tags: { endpoint: 'checkout' } },
  );

  checkoutDuration.add(checkoutRes.timings.duration);
  const checkoutOk = check(checkoutRes, {
    'checkout status 200': (r) => r.status === 200,
    'checkout code 201': (r) => {
      try {
        return r.json('code') === 201;
      } catch (e) {
        return false;
      }
    },
  });
  checkoutFailures.add(!checkoutOk);
}
