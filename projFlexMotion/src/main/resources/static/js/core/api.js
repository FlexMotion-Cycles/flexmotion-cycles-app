import { auth } from './auth.js';

/** The REST API is served by the same Spring Boot application as the pages. */
const API_BASE = '/api';
const REQUEST_TIMEOUT_MS = 10000;
const NETWORK_ERROR = 0;

const DEFAULT_MESSAGES = {
    [NETWORK_ERROR]: 'We could not reach the server. Check your connection and try again.',
    400: 'Some of the information sent is not valid.',
    401: 'Please log in to continue.',
    403: 'Your account cannot do this.',
    404: 'We could not find what you asked for.',
    409: 'This cannot be done right now.',
    500: 'Something went wrong on our side. Please try again.',
};

export class ApiError extends Error {
    constructor(status, message, problem = null) {
        super(message);
        this.name = 'ApiError';
        /** HTTP status, or 0 when the server could not be reached. */
        this.status = status;
        /** Problem details body sent by the API (type, title, status, detail), if any. */
        this.problem = problem;
    }

    get isNetworkError() {
        return this.status === NETWORK_ERROR;
    }

    get isUnauthorized() {
        return this.status === 401;
    }

    get isForbidden() {
        return this.status === 403;
    }

    get isNotFound() {
        return this.status === 404;
    }

    get isConflict() {
        return this.status === 409;
    }
}

function defaultMessage(status) {
    if (DEFAULT_MESSAGES[status]) {
        return DEFAULT_MESSAGES[status];
    }
    return status >= 500 ? DEFAULT_MESSAGES[500] : DEFAULT_MESSAGES[400];
}

async function readBody(response) {
    if (response.status === 204) {
        return null;
    }
    const type = response.headers.get('Content-Type') ?? '';
    if (type.includes('json')) {
        return response.json();
    }
    const text = await response.text();
    return text || null;
}

function toApiError(status, body) {
    const problem = body && typeof body === 'object' ? body : null;
    // Business rule messages (4xx) are meant for the user; server errors (5xx) are not.
    const detail = status < 500 ? problem?.detail : null;
    return new ApiError(status, detail || defaultMessage(status), problem);
}

function send(method, path, body, authorization, signal) {
    const headers = {
        Accept: 'application/json',
        // Asks Spring Security for a plain 401 instead of the browser's Basic login popup.
        'X-Requested-With': 'XMLHttpRequest',
    };
    if (authorization) {
        headers.Authorization = authorization;
    }
    if (body !== undefined) {
        headers['Content-Type'] = 'application/json';
    }
    return fetch(API_BASE + path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        signal,
    });
}

async function request(method, path, { body, signal } = {}) {
    const timeout = AbortSignal.timeout(REQUEST_TIMEOUT_MS);
    const combinedSignal = signal ? AbortSignal.any([signal, timeout]) : timeout;
    const authorization = auth.authorizationHeader();
    let response;
    try {
        response = await send(method, path, body, authorization, combinedSignal);
        if (response.status === 401 && authorization) {
            // The stored credentials are wrong or expired: forget them and retry once without
            // them, so public endpoints keep working and protected ones answer 401 again.
            auth.logout();
            response = await send(method, path, body, null, combinedSignal);
        }
    } catch (error) {
        if (signal?.aborted) {
            throw error;
        }
        throw new ApiError(NETWORK_ERROR, defaultMessage(NETWORK_ERROR));
    }
    const data = await readBody(response).catch(() => null);
    if (!response.ok) {
        throw toApiError(response.status, data);
    }
    return data;
}

export const api = {
    get: (path, options) => request('GET', path, options),
    post: (path, body, options) => request('POST', path, { ...options, body }),
    put: (path, body, options) => request('PUT', path, { ...options, body }),
    patch: (path, body, options) => request('PATCH', path, { ...options, body }),
    delete: (path, options) => request('DELETE', path, options),
};