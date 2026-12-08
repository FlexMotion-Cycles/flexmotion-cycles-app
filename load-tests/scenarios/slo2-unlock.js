// SLO2: unlocking a vehicle is fast. p95 of POST /api/trips < 500 ms with 50 concurrent
// users (Product Specs, section 4.1). This is the unlock for immediate use: the platform
// checks the rules, authorizes the deposit (BR16) and sends the unlock command; the trip
// starts only when the lock opens (BR7), so the answer is 202. A rider with a trip in
// progress cannot unlock another e-bike, so every iteration uses its own pool slot: rider n
// unlocks e-bike n. The slots are used up, so every run needs a fresh database.
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';

import { riderParams } from '../lib/auth.js';
import { BASE_URL, slots, vehicleCode } from '../lib/config.js';
import { recordServerErrors } from '../lib/metrics.js';

const USERS = 50;
const UNLOCKS_PER_USER = 4;
/** Slots 201–400 of the seeded pool, after the SLO1 slots. */
const FIRST_SLOT = 201;
/** Four unlocks of about one second each fit with a wide margin. */
const MAX_DURATION_SECONDS = 30;
const GRACEFUL_STOP_SECONDS = 10;
const P95_TARGET_MS = 500;
/** Pause between two unlocks of the same virtual user, as in SLO1 and SLO3. */
const THINK_TIME_SECONDS = 1;
const ACCEPTED = 202;
/** The trip waits for the lock to open (MQTT adapter) or has already started (fake one). */
const TRIP_REQUESTED = ['UNLOCK_REQUESTED', 'ACTIVE'];
const RIDERS = slots(FIRST_SLOT, USERS * UNLOCKS_PER_USER);

export const slo2 = {
    key: 'slo2',
    name: 'slo2_unlock',
    riderSlots: RIDERS,
    lengthSeconds: MAX_DURATION_SECONDS + GRACEFUL_STOP_SECONDS,
    options: {
        executor: 'per-vu-iterations',
        exec: 'slo2Unlock',
        vus: USERS,
        iterations: UNLOCKS_PER_USER,
        maxDuration: `${MAX_DURATION_SECONDS}s`,
        gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
    thresholds: {
        'http_req_duration{scenario:slo2_unlock}': [`p(95)<${P95_TARGET_MS}`],
        // Every unlock must be accepted: refusals are fast and would hide a slow p95.
        'checks{scenario:slo2_unlock}': ['rate==1'],
    },
};

export function slo2Unlock(data) {
    // iterationInTest numbers this scenario's iterations 0, 1, ... across all its VUs.
    const slot = RIDERS[exec.scenario.iterationInTest];
    const response = http.post(`${BASE_URL}/api/trips`,
            JSON.stringify({ vehicleCode: vehicleCode(slot) }),
            riderParams(data.tokens[slot], 'POST /api/trips'));
    recordServerErrors(response);
    check(response, {
        'unlock accepted (202)': (r) => r.status === ACCEPTED,
        'trip requested for the e-bike': (r) => r.status === ACCEPTED
                && r.json('vehicleCode') === vehicleCode(slot)
                && TRIP_REQUESTED.includes(r.json('status')),
    });
    sleep(THINK_TIME_SECONDS);
}
