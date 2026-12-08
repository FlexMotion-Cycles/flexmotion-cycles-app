// SLO7: an unlock is confirmed promptly. p95 of the time from POST /api/trips until the trip
// is ACTIVE < 5 s with 50 concurrent users (Product Specs, section 4.1). The 202 of the unlock
// (SLO2) only means that the command was sent; the trip starts when the fleet simulator opens
// the lock and the backend processes its lock-open reading (BR7). Each rider polls
// GET /api/trips/{id} until then. Slots 451–500 are the e-bikes the simulator knows in its
// loadtest profile; they are used up, so every run needs a fresh database.
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';

import { riderParams } from '../lib/auth.js';
import { BASE_URL, slots, vehicleCode } from '../lib/config.js';
import { recordServerErrors } from '../lib/metrics.js';

const USERS = 50;
/** Slots 451–500: the e-bikes of the fleet simulator's loadtest profile. */
const FIRST_SLOT = 451;
const TARGET_MS = 5000;
/** How often a rider asks whether the trip started: the measure is at most this much late. */
const POLL_INTERVAL_SECONDS = 0.25;
/** Three times the target: a trip not ACTIVE by then counts as never confirmed. */
const CONFIRMATION_TIMEOUT_MS = 3 * TARGET_MS;
/** One unlock (at most 10 s) and the polling (at most 15 s) fit in it. */
const MAX_DURATION_SECONDS = 30;
const GRACEFUL_STOP_SECONDS = 10;
const ACCEPTED = 202;
const OK = 200;
const ACTIVE = 'ACTIVE';
const RIDERS = slots(FIRST_SLOT, USERS);

/** Time from sending the unlock until the trip is seen ACTIVE. */
const confirmationTime = new Trend('unlock_confirmation_time', true);
/** Accepted unlocks whose trip was not ACTIVE within the timeout. */
const unconfirmed = new Counter('unlock_confirmation_timeouts');

export const slo7 = {
    key: 'slo7',
    name: 'slo7_unlock_confirmation',
    riderSlots: RIDERS,
    lengthSeconds: MAX_DURATION_SECONDS + GRACEFUL_STOP_SECONDS,
    options: {
        // Every VU unlocks its own e-bike as soon as the scenario starts: 50 at once.
        executor: 'per-vu-iterations',
        exec: 'slo7UnlockConfirmation',
        vus: USERS,
        iterations: 1,
        maxDuration: `${MAX_DURATION_SECONDS}s`,
        gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
    thresholds: {
        unlock_confirmation_time: [`p(95)<${TARGET_MS}`],
        unlock_confirmation_timeouts: ['count==0'],
        // Every unlock must be accepted and confirmed: a refusal never reaches the Trend.
        'checks{scenario:slo7_unlock_confirmation}': ['rate==1'],
    },
};

export function slo7UnlockConfirmation(data) {
    const slot = RIDERS[exec.scenario.iterationInTest];
    const token = data.tokens[slot];
    const sentAt = Date.now();
    const unlock = http.post(`${BASE_URL}/api/trips`,
            JSON.stringify({ vehicleCode: vehicleCode(slot) }),
            riderParams(token, 'POST /api/trips'));
    recordServerErrors(unlock);
    if (!check(unlock, { 'unlock accepted (202)': (r) => r.status === ACCEPTED })) {
        return;
    }
    const confirmed = waitUntilActive(unlock.json('id'), token, sentAt);
    confirmationTime.add(Date.now() - sentAt);
    // Adding 0 as well keeps the counter in the summary, so its threshold always has data.
    unconfirmed.add(confirmed ? 0 : 1);
    check(confirmed, { 'trip ACTIVE (lock opened)': (isActive) => isActive });
}

/** Asks for the trip until it is ACTIVE or the timeout passes; true if it became ACTIVE. */
function waitUntilActive(tripId, token, sentAt) {
    const params = riderParams(token, 'GET /api/trips/{id}');
    while (Date.now() - sentAt < CONFIRMATION_TIMEOUT_MS) {
        const trip = http.get(`${BASE_URL}/api/trips/${tripId}`, params);
        recordServerErrors(trip);
        if (trip.status === OK && trip.json('status') === ACTIVE) {
            return true;
        }
        sleep(POLL_INTERVAL_SECONDS);
    }
    return false;
}
