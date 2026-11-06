import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const VUS = Number(__ENV.VUS || 50);
// Seconds a farmer "thinks" between screens. Use THINK=0 for a pure stress test.
const THINK = __ENV.THINK !== undefined ? Number(__ENV.THINK) : 1;

export const options = {
  stages: [
    { duration: '20s', target: VUS },   // ramp up
    { duration: '60s', target: VUS },   // hold
    { duration: '10s', target: 0 },     // ramp down
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    // One threshold per step also makes k6 print that step's timings separately.
    'http_req_duration{step:dial}': ['p(95)<300'],
    'http_req_duration{step:calendar}': ['p(95)<500'],
    'http_req_duration{step:register}': ['p(95)<800'],
  },
};

function ussd(phone, text, step) {
  const res = http.post(`${BASE}/ussd`, { phoneNumber: phone, text: text }, { tags: { step: step } });
  check(res, {
    'status is 200': (r) => r.status === 200,
    'valid USSD reply': (r) => r.body.startsWith('CON ') || r.body.startsWith('END '),
  });
}

function pause() {
  if (THINK > 0) sleep(THINK * (0.5 + Math.random()));
}

export default function () {
  // Each virtual user is one farmer with their own number: +254799000001, +254799000002, ...
  const phone = `+254799${String(__VU).padStart(6, '0')}`;

  if (__ITER === 0) {
    ussd(phone, '1*1*1', 'register');   // first visit: register a cassava plot
    pause();
  }
  ussd(phone, '', 'dial');               // open the main menu
  pause();
  ussd(phone, '2', 'calendar');          // view crop calendar (the heaviest read)
  pause();
}