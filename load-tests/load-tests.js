// k6 load tests of the SLOs of the Product Specs report, section 4.1 (FM-793).
// Single entry point: each SLO is a scenario in scenarios/, shared code is in lib/.
// The scenarios run one after the other, so the load of one never changes the latencies
// measured by the next. SCENARIOS=slo3,... runs only some of them.
import { loginRiders } from './lib/auth.js';
import { SELECTED_SCENARIOS } from './lib/config.js';
import { SERVER_ERRORS_THRESHOLD } from './lib/metrics.js';
import { slo1 } from './scenarios/slo1-reserve.js';
import { slo2 } from './scenarios/slo2-unlock.js';
import { slo3 } from './scenarios/slo3-stations.js';
import { slo4 } from './scenarios/slo4-telemetry-lag.js';
import { slo5 } from './scenarios/slo5-double-reservation.js';
import { slo7 } from './scenarios/slo7-unlock-confirmation.js';

// k6 calls each scenario's exec function by name, so the entry point must export it.
export { slo1Reserve } from './scenarios/slo1-reserve.js';
export { slo2Unlock } from './scenarios/slo2-unlock.js';
export { slo3Stations } from './scenarios/slo3-stations.js';
export { slo4TelemetryLag } from './scenarios/slo4-telemetry-lag.js';
export { slo5DoubleReservation } from './scenarios/slo5-double-reservation.js';
export { slo7UnlockConfirmation } from './scenarios/slo7-unlock-confirmation.js';

/**
 * Every scenario, in the order they run. SLO3 goes first, while the search still sees the
 * whole fleet: the scenarios after it reserve and unlock e-bikes. SLO7 comes after them, as
 * its trips start for real and leave their e-bikes in use. SLO4 goes last, so the maximum
 * telemetry lag it reads covers the whole run.
 */
const ALL_SCENARIOS = [slo3, slo1, slo2, slo5, slo7, slo4];
/** Pause between two scenarios, so the backend settles before the next measurement. */
const PAUSE_BETWEEN_SECONDS = 10;
/** Logging in hundreds of riders (one BCrypt check each) takes a while. */
const SETUP_TIMEOUT = '5m';

const scenarios = select(ALL_SCENARIOS, SELECTED_SCENARIOS);

export const options = {
    scenarios: schedule(scenarios),
    thresholds: Object.assign({ server_errors: [SERVER_ERRORS_THRESHOLD] },
            ...scenarios.map((scenario) => scenario.thresholds)),
    setupTimeout: SETUP_TIMEOUT,
};

/** Logs in, once, every rider the selected scenarios use; all VUs share the tokens. */
export function setup() {
    const riderSlots = [...new Set(scenarios.flatMap((scenario) => scenario.riderSlots))];
    return { tokens: loginRiders(riderSlots) };
}

function select(all, keys) {
    if (keys.length === 0) {
        return all;
    }
    const unknown = keys.filter((key) => !all.some((scenario) => scenario.key === key));
    if (unknown.length > 0) {
        throw new Error(`Unknown scenarios: ${unknown.join(', ')}; valid ones: `
                + all.map((scenario) => scenario.key).join(', '));
    }
    return all.filter((scenario) => keys.includes(scenario.key));
}

/** Each scenario starts after the previous one has ended, plus a pause. */
function schedule(selected) {
    const scheduled = {};
    let startSeconds = 0;
    for (const scenario of selected) {
        scheduled[scenario.name] = { ...scenario.options, startTime: `${startSeconds}s` };
        startSeconds += scenario.lengthSeconds + PAUSE_BETWEEN_SECONDS;
    }
    return scheduled;
}
