// SLO5: no vehicle is reserved twice. When 50 users reserve the same e-bike at once, exactly
// one request succeeds (201) and the others receive 409 Conflict (Product Specs, section
// 4.1). The e-bike is read with an optimistic lock that bumps its version, so of two
// concurrent reservations only one commits; a request that arrives after that commit finds
// the e-bike RESERVED (BR5). Riders 401–450 all try e-bike 401.
import { check } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';
import { Counter } from 'k6/metrics';

import { riderParams } from '../lib/auth.js';
import { BASE_URL, slots, vehicleCode } from '../lib/config.js';
import { recordServerErrors } from '../lib/metrics.js';

const USERS = 50;
/** Riders 401–450 of the seeded pool, after the SLO2 slots. */
const FIRST_SLOT = 401;
/** The one e-bike every rider wants: e-bike 401. */
const TARGET_VEHICLE = vehicleCode(FIRST_SLOT);
/** One request per user; the margin only covers a slow backend. */
const MAX_DURATION_SECONDS = 30;
const GRACEFUL_STOP_SECONDS = 10;
const CREATED = 201;
const CONFLICT = 409;
/** Detail of the 409 the API gives when the optimistic lock rejects a commit. */
const VERSION_CONFLICT_DETAIL = 'The data was changed by another request, please try again';
const RIDERS = slots(FIRST_SLOT, USERS);

const created = new Counter('double_reservation_created');
const conflicts = new Counter('double_reservation_conflicts');
/** Information only: the 409s of requests that really ran at the same time (lost the lock). */
const versionConflicts = new Counter('double_reservation_version_conflicts');

export const slo5 = {
    key: 'slo5',
    name: 'slo5_double_reservation',
    riderSlots: RIDERS,
    lengthSeconds: MAX_DURATION_SECONDS + GRACEFUL_STOP_SECONDS,
    options: {
        // Every VU sends its single request as soon as the scenario starts.
        executor: 'per-vu-iterations',
        exec: 'slo5DoubleReservation',
        vus: USERS,
        iterations: 1,
        maxDuration: `${MAX_DURATION_SECONDS}s`,
        gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
    thresholds: {
        double_reservation_created: ['count==1'],
        double_reservation_conflicts: [`count==${USERS - 1}`],
        'checks{scenario:slo5_double_reservation}': ['rate==1'],
    },
};

export function slo5DoubleReservation(data) {
    const slot = RIDERS[exec.scenario.iterationInTest];
    const response = http.post(`${BASE_URL}/api/reservations`,
            JSON.stringify({ vehicleCode: TARGET_VEHICLE }),
            riderParams(data.tokens[slot], 'POST /api/reservations'));
    recordServerErrors(response);
    // Adding 0 as well keeps every counter in the summary, so its threshold always has data.
    created.add(response.status === CREATED ? 1 : 0);
    conflicts.add(response.status === CONFLICT ? 1 : 0);
    versionConflicts.add(response.status === CONFLICT
            && response.json('detail') === VERSION_CONFLICT_DETAIL ? 1 : 0);
    check(response, {
        'reserved (201) or refused (409)': (r) => r.status === CREATED || r.status === CONFLICT,
    });
}
