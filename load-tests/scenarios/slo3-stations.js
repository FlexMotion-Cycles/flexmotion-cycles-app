// SLO3: station search is fast. p95 of GET /api/stations < 300 ms with 100 concurrent users
// (Product Specs, section 4.1). The search only reads, so any seeded rider can run it.
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';

import { riderParams } from '../lib/auth.js';
import { BASE_URL, slots } from '../lib/config.js';
import { recordServerErrors } from '../lib/metrics.js';

const USERS = 100;
const DURATION_SECONDS = 60;
const GRACEFUL_STOP_SECONDS = 10;
const P95_TARGET_MS = 300;
/** A user looks at the map for a moment before searching again. */
const THINK_TIME_SECONDS = 1;
const OK = 200;
const RIDERS = slots(1, USERS);

export const slo3 = {
    key: 'slo3',
    name: 'slo3_stations',
    riderSlots: RIDERS,
    lengthSeconds: DURATION_SECONDS + GRACEFUL_STOP_SECONDS,
    options: {
        executor: 'constant-vus',
        exec: 'slo3Stations',
        vus: USERS,
        duration: `${DURATION_SECONDS}s`,
        gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
    thresholds: {
        'http_req_duration{scenario:slo3_stations}': [`p(95)<${P95_TARGET_MS}`],
        'checks{scenario:slo3_stations}': ['rate==1'],
    },
};

export function slo3Stations(data) {
    // Each virtual user is one rider; VU ids start at 1.
    const rider = RIDERS[(exec.vu.idInTest - 1) % USERS];
    const response = http.get(`${BASE_URL}/api/stations`,
            riderParams(data.tokens[rider], 'GET /api/stations'));
    recordServerErrors(response);
    check(response, {
        'stations listed (200)': (r) => r.status === OK,
        'stations returned': (r) => r.status === OK && r.json().length > 0,
    });
    sleep(THINK_TIME_SECONDS);
}
