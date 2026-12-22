// Settings of the load tests. Environment values come from the k6 service of
// docker-compose.yml; nothing environment-specific is written here (AGENTS.md, section 8).

/** Digits of the slot number in the seeded codes, e.g. rider-0001 and LT-0001. */
const SLOT_DIGITS = 4;

/** Base URL of the backend, e.g. http://backend:8080 inside the Compose network. */
export const BASE_URL = required('BASE_URL');

/** Password of every seeded rider (LoadTestDataSeeder, loadtest profile). */
export const RIDER_PASSWORD = required('LOADTEST_PASSWORD');

export const CLIENT_MANAGER_EMAIL = 'client-manager@loadtest.flexmotion.test';

/** Scenario keys to run, from SCENARIOS="slo1,slo3"; empty runs them all. */
export const SELECTED_SCENARIOS = (__ENV.SCENARIOS || '')
        .split(',')
        .map((key) => key.trim().toLowerCase())
        .filter((key) => key !== '');

/** A request still unanswered after this long counts as a timeout (SLO6). */
export const REQUEST_TIMEOUT = '10s';

/** Email of rider n, as LoadTestDataSeeder creates it; slots start at 1. */
export function riderEmail(slot) {
    return `rider-${padded(slot)}@loadtest.flexmotion.test`;
}

/** Code of e-bike n, as LoadTestDataSeeder creates it (LT-%04d); slots start at 1. */
export function vehicleCode(slot) {
    return `LT-${padded(slot)}`;
}

/** Slots first, first + 1, ..., first + count - 1. */
export function slots(first, count) {
    return Array.from({ length: count }, (_, index) => first + index);
}

function padded(slot) {
    return String(slot).padStart(SLOT_DIGITS, '0');
}

function required(name) {
    const value = __ENV[name];
    if (!value) {
        throw new Error(`Missing environment variable ${name}; see load-tests/README.md`);
    }
    return value;
}
