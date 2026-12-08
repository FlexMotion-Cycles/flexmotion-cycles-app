import { Rate } from 'k6/metrics';

/** SLO6: server errors (5xx) and timeouts stay below 1 % of the requests of the run. */
export const SERVER_ERRORS_THRESHOLD = 'rate<0.01';

/**
 * Share of requests answered with a server error (5xx) or not answered at all (status 0:
 * timeout or connection error). 4xx are business answers, such as the 409 that SLO5
 * expects, so they do not count.
 */
export const serverErrors = new Rate('server_errors');

export function recordServerErrors(response) {
    serverErrors.add(response.status === 0 || response.status >= 500);
}
