import { check, sleep } from 'k6';
import http from 'k6/http';
import { Trend } from 'k6/metrics';

import { riderParams } from '../lib/auth.js';
import { BASE_URL, CLIENT_MANAGER_EMAIL, REQUEST_TIMEOUT, RIDER_PASSWORD } from '../lib/config.js';
import { recordServerErrors } from '../lib/metrics.js';

const WINDOW_SECONDS = 60;
const MAX_DURATION_SECONDS = WINDOW_SECONDS + 30;
const GRACEFUL_STOP_SECONDS = 10;
const TARGET_READINGS_PER_SECOND = 40;
const MIN_READINGS_SHARE = 0.9;
const MAX_LAG_SECONDS = 5;
const DAY_MILLIS = 24 * 60 * 60 * 1000;
const OK = 200;

const readingsPerSecond = new Trend('telemetry_readings_per_second');
const meanLag = new Trend('telemetry_mean_lag_seconds');
const maxLag = new Trend('telemetry_max_lag_seconds');

export const slo4 = {
    key: 'slo4',
    name: 'slo4_telemetry_lag',
    riderSlots: [],
    lengthSeconds: MAX_DURATION_SECONDS + GRACEFUL_STOP_SECONDS,
    options: {
        executor: 'per-vu-iterations',
        exec: 'slo4TelemetryLag',
        vus: 1,
        iterations: 1,
        maxDuration: `${MAX_DURATION_SECONDS}s`,
        gracefulStop: `${GRACEFUL_STOP_SECONDS}s`,
    },
    thresholds: {
        telemetry_readings_per_second: [
            `min>=${TARGET_READINGS_PER_SECOND * MIN_READINGS_SHARE}`],
        telemetry_mean_lag_seconds: [`max<${MAX_LAG_SECONDS}`],
        'checks{scenario:slo4_telemetry_lag}': ['rate==1'],
    },
};

export function slo4TelemetryLag() {
    const login = http.post(`${BASE_URL}/api/auth/login`,
            JSON.stringify({ email: CLIENT_MANAGER_EMAIL, password: RIDER_PASSWORD }),
            {
                headers: { 'Content-Type': 'application/json' },
                tags: { name: 'POST /api/auth/login' },
                timeout: REQUEST_TIMEOUT,
            });
    recordServerErrors(login);
    if (!check(login, { 'client manager logged in (200)': (r) => r.status === OK })) {
        return;
    }
    const token = login.json('token');
    const before = technicalIndicators(token);
    sleep(WINDOW_SECONDS);
    const after = technicalIndicators(token);
    if (!check([before, after], {
        'indicators read (200)': (both) => both.every((indicators) => indicators !== null),
    })) {
        return;
    }
    const readings = after.telemetryReadings - before.telemetryReadings;
    readingsPerSecond.add(readings / WINDOW_SECONDS);
    if (!check(after, { 'telemetry lag measured': (t) => readings > 0
            && t.meanTelemetryLagSeconds !== null })) {
        return;
    }
    meanLag.add((totalLag(after) - totalLag(before)) / readings);
    maxLag.add(after.maxTelemetryLagSeconds);
}

function totalLag(indicators) {
    return (indicators.meanTelemetryLagSeconds || 0) * indicators.telemetryReadings;
}

function technicalIndicators(token) {
    const now = Date.now();
    const response = http.get(`${BASE_URL}/api/client/indicators`
            + `?from=${isoDate(now - DAY_MILLIS)}&to=${isoDate(now)}`,
            riderParams(token, 'GET /api/client/indicators'));
    recordServerErrors(response);
    return response.status === OK ? response.json('technical') : null;
}

function isoDate(millis) {
    return new Date(millis).toISOString().slice(0, 10);
}
