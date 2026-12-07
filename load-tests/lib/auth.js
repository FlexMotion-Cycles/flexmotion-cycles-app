import http from 'k6/http';

import { BASE_URL, REQUEST_TIMEOUT, RIDER_PASSWORD, riderEmail } from './config.js';
import { recordServerErrors } from './metrics.js';

/** Logins sent together by http.batch; small, as each one costs a BCrypt check. */
const LOGIN_BATCH_SIZE = 25;
const OK = 200;
const JSON_TYPE = 'application/json';

/** Logs the riders in, a batch at a time, and returns their tokens by slot. */
export function loginRiders(riderSlots) {
    const tokens = {};
    for (let start = 0; start < riderSlots.length; start += LOGIN_BATCH_SIZE) {
        const batch = riderSlots.slice(start, start + LOGIN_BATCH_SIZE);
        const responses = http.batch(batch.map((slot) => ({
            method: 'POST',
            url: `${BASE_URL}/api/auth/login`,
            body: JSON.stringify({ email: riderEmail(slot), password: RIDER_PASSWORD }),
            params: {
                headers: { 'Content-Type': JSON_TYPE },
                tags: { name: 'POST /api/auth/login' },
                timeout: REQUEST_TIMEOUT,
            },
        })));
        responses.forEach((response, index) => {
            recordServerErrors(response);
            if (response.status !== OK) {
                throw new Error(`Login of ${riderEmail(batch[index])} answered `
                        + `${response.status}; was the backend started with `
                        + 'SPRING_PROFILES_ACTIVE=loadtest?');
            }
            tokens[batch[index]] = response.json('token');
        });
    }
    return tokens;
}

/** Request parameters of a logged-in rider: bearer token, a readable name and the timeout. */
export function riderParams(token, name) {
    return {
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': JSON_TYPE },
        tags: { name },
        timeout: REQUEST_TIMEOUT,
    };
}
