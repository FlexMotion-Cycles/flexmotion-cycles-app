// SLO1: reserving a vehicle is fast. p95 of POST /api/reservations < 500 ms with 50
// concurrent users (Product Specs, section 4.1). A reservation holds its e-bike for 15 min
// and a rider can hold only one (BR5), so every iteration uses its own pool slot: rider n
// reserves e-bike n. The slots are used up, so every run needs a fresh database.
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';

import { riderParams } from '../lib/auth.js';
import { BASE_URL, slots, vehicleCode } from '../lib/config.js';
import { recordServerErrors } from '../lib/metrics.js';

const USERS = 50;
const RESERVATIONS_PER_USER = 4;
/** Slots 1–200 of the seeded pool; SLO2 and SLO5 use the slots after them. */
const FIRST_SLOT = 1;
/** Four reservations of about one second each fit with a wide margin. */
const MAX_DURATION_SECONDS = 30;
const GRACEFUL_STOP_SECONDS = 10;
const P95_TARGET_MS = 500;
/** Pause between two reservations of the same virtual user, as in SLO3. */
const THINK_TIME_SECONDS = 1;
const CREATED = 201;
const RIDERS = slots(FIRST_SLOT, USERS * RESERVATIONS_PER_USER);

export const slo1 = {
    key: 'slo1',
    name: 'slo1_reserve',
    riderSlots: RIDERS,
    lengthSeconds: MAX_DURATION_SECONDS + GRACEFUL_STOP_SECONDS,
    options: {
        executor: 'per-vu-iterations',
        exec: 'slo1Reserve',
        vus: USERS,
        iterations: RESERVATIONS_PER_USER,
        maxDuration: `${MAX_DURATION_SECONDS}s`,
        gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
    thresholds: {
        'http_req_duration{scenario:slo1_reserve}': [`p(95)<${P95_TARGET_MS}`],
        // Every reservation must succeed: refusals are fast and would hide a slow p95.
        'checks{scenario:slo1_reserve}': ['rate==1'],
    },
};

export function slo1Reserve(data) {
    // iterationInTest numbers this scenario's iterations 0, 1, ... across all its VUs.
    const slot = RIDERS[exec.scenario.iterationInTest];
    const response = http.post(`${BASE_URL}/api/reservations`,
            JSON.stringify({ vehicleCode: vehicleCode(slot) }),
            riderParams(data.tokens[slot], 'POST /api/reservations'));
    recordServerErrors(response);
    check(response, {
        'reservation created (201)': (r) => r.status === CREATED,
        'e-bike held for the rider': (r) => r.status === CREATED
                && r.json('vehicleCode') === vehicleCode(slot)
                && r.json('status') === 'ACTIVE',
    });
    sleep(THINK_TIME_SECONDS);
}
