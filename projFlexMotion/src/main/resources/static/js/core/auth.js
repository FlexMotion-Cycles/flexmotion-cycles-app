import { api } from './api.js';

const STORAGE_KEY = 'fm.session';
const LOGIN_PAGE = '/login';
const NEXT_PARAM = 'next';
const REASON_PARAM = 'reason';

const listeners = new Set();

/** The stored session, or null when there is none or its token has expired. */
function readSession() {
    let session;
    try {
        session = JSON.parse(window.sessionStorage.getItem(STORAGE_KEY));
    } catch {
        session = null;
    }
    if (session && !(session.token && Date.parse(session.expiresAt) > Date.now())) {
        window.sessionStorage.removeItem(STORAGE_KEY);
        return null;
    }
    return session;
}

function notify() {
    const user = auth.currentUser();
    listeners.forEach((listener) => listener(user));
}

/** Only a path on this site, so ?next= cannot send the user to another website. */
function isSafeLocalPath(path) {
    return typeof path === 'string' && path.startsWith('/') && !path.startsWith('//')
            && !path.startsWith('/\\');
}

export const auth = {
    /** Logs in through the API (US-01) and keeps the access token for this tab. */
    async login(email, password) {
        const session = await api.post('/auth/login', { email, password }, { anonymous: true });
        window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify({
            token: session.token,
            expiresAt: session.expiresAt,
            user: session.user,
        }));
        notify();
        return session.user;
    },

    logout() {
        window.sessionStorage.removeItem(STORAGE_KEY);
        notify();
    },

    /** { id, name, email, role } of the logged-in user, or null. */
    currentUser() {
        return readSession()?.user ?? null;
    },

    isLoggedIn() {
        return readSession() !== null;
    },

    /** Value of the Authorization header for the API, or null when nobody is logged in. */
    authorizationHeader() {
        const session = readSession();
        return session ? `Bearer ${session.token}` : null;
    },

    /** Login page URL that brings the user back to the current page afterwards. */
    loginUrl(reason) {
        const url = new URL(LOGIN_PAGE, window.location.origin);
        const here = window.location.pathname + window.location.search + window.location.hash;
        if (window.location.pathname !== LOGIN_PAGE) {
            url.searchParams.set(NEXT_PARAM, here);
        }
        if (reason) {
            url.searchParams.set(REASON_PARAM, reason);
        }
        return url.pathname + url.search;
    },

    /** Sends the visitor to the login page ("required" or "expired" explains why). */
    redirectToLogin(reason = 'required') {
        window.location.assign(this.loginUrl(reason));
    },

    /** Page to open after logging in: the ?next= path when it is safe, else the fallback. */
    nextPage(fallback = '/') {
        const next = new URLSearchParams(window.location.search).get(NEXT_PARAM);
        return isSafeLocalPath(next) ? next : fallback;
    },

    /** Why the login page was opened (?reason=), or null. */
    loginReason() {
        return new URLSearchParams(window.location.search).get(REASON_PARAM);
    },

    /** Calls listener(user) on every login and logout; returns a function that stops it. */
    onChange(listener) {
        listeners.add(listener);
        return () => listeners.delete(listener);
    },
};