import { ApiError } from '../core/api.js';
import { auth } from '../core/auth.js';
import {
    checkRequired,
    clearErrorsOnInput,
    initCapsLockHint,
    initPasswordToggle,
} from '../core/forms.js';
import {
    DURATION,
    EASE,
    budgetedStagger,
    gsap,
    isMotionEnabled,
    leavePage,
    shake,
    show,
} from '../core/motion.js';
import { setBusy } from '../core/ui.js';

/** Page opened after logging in when the URL has no ?next= page. */
const AFTER_LOGIN_PAGE = '/stations';

/** Pages of each staff role; the first one opens after logging in. */
const STAFF_PAGES = {
    OPERATOR: ['/operator', '/hub', '/maintenance', '/fleet'],
    CLIENT_MANAGER: ['/client'],
    ADMIN: ['/admin'],
};

/** Messages for ?reason= (set by auth.redirectToLogin). Unknown reasons show nothing. */
const REASON_MESSAGES = {
    required: 'Please log in to continue.',
    expired: 'Please log in again. Your session ended or your details were not accepted.',
};

const REQUIRED_MESSAGES = {
    email: 'Enter your email.',
    password: 'Enter your password.',
};

const LOGIN_REFUSED_MESSAGE = 'The email or password is not correct.';
const LOGIN_FAILED_MESSAGE = 'We could not log you in. Please try again.';
const ACCOUNT_LOCKED = 423;
const MINUTE_MS = 60 * 1000;

const form = document.querySelector('[data-login-form]');
const submitButton = form.querySelector('[type="submit"]');
const errorAlert = form.querySelector('[data-login-error]');

function showAlert(alert, message) {
    alert.textContent = message;
    alert.hidden = false;
}

function hideAlert(alert) {
    alert.hidden = true;
    alert.textContent = '';
}

/** Explains why the visitor is here, or who is already logged in. */
function showNotice() {
    const notice = document.querySelector('[data-login-notice]');
    const user = auth.currentUser();
    const message = REASON_MESSAGES[auth.loginReason()]
            ?? (user && `You are logged in as ${user.email}. Log in again to switch account.`);
    if (notice && message) {
        showAlert(notice, message);
    }
}

/** BR3: the account is locked; the time is rounded up so it is never shown too early. */
function lockedMessage(lockedUntil) {
    const end = Date.parse(lockedUntil);
    if (Number.isNaN(end)) {
        return 'Too many failed attempts. Please try again in 15 minutes.';
    }
    const time = new Date(Math.ceil(end / MINUTE_MS) * MINUTE_MS)
            .toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    return `Too many failed attempts. You can try again at ${time}.`;
}

function errorMessage(error) {
    if (error instanceof ApiError) {
        if (error.status === ACCOUNT_LOCKED) {
            return lockedMessage(error.problem?.lockedUntil);
        }
        // ApiError messages are written for users; a 401 here means wrong details.
        return error.isUnauthorized ? LOGIN_REFUSED_MESSAGE : error.message;
    }
    return LOGIN_FAILED_MESSAGE;
}

/** Riders go back to the page they came from; staff only when it is a page of their role. */
function pageAfterLogin(user) {
    const staffPages = STAFF_PAGES[user.role];
    if (!staffPages) {
        return auth.nextPage(AFTER_LOGIN_PAGE);
    }
    const next = auth.nextPage(staffPages[0]);
    const { pathname } = new URL(next, window.location.origin);
    return staffPages.includes(pathname) ? next : staffPages[0];
}

async function logIn(event) {
    event.preventDefault();
    hideAlert(errorAlert);
    const invalid = checkRequired(form, REQUIRED_MESSAGES);
    if (invalid.length) {
        invalid[0].focus();
        shake(form);
        return;
    }
    setBusy(submitButton, true);
    try {
        const user = await auth.login(form.elements.email.value.trim(),
                form.elements.password.value);
        leavePage(pageAfterLogin(user));
    } catch (error) {
        setBusy(submitButton, false);
        showAlert(errorAlert, errorMessage(error));
        shake(form);
    }
}

/** Illustration: the roads fade in, the stations pop up, then the trip is drawn. */
function drawMap(map) {
    if (!map) {
        return;
    }
    if (!isMotionEnabled()) {
        show(map);
        return;
    }
    const roads = map.querySelectorAll('[data-map-road]');
    const stations = map.querySelectorAll('[data-map-station]');
    const route = map.querySelector('[data-map-route]');
    gsap.timeline({ delay: DURATION.standard })
            .set(map, { autoAlpha: 1 })
            .from(roads, {
                autoAlpha: 0,
                duration: DURATION.slow,
                stagger: budgetedStagger(roads.length),
            })
            .from(stations, {
                scale: 0,
                transformOrigin: '50% 50%',
                ease: 'back.out(1.7)',
                stagger: budgetedStagger(stations.length),
            }, '<50%')
            // The route has pathLength="1", so a dash of length 1 covers all of it.
            .fromTo(route, { strokeDasharray: 1, strokeDashoffset: 1 }, {
                strokeDashoffset: 0,
                duration: DURATION.slow * 2,
                ease: EASE.move,
            });
}

form.addEventListener('submit', logIn);
clearErrorsOnInput(form);
initPasswordToggle(form.querySelector('[data-password-toggle]'));
initCapsLockHint(form.elements.password, form.querySelector('[data-capslock]'));
showNotice();
drawMap(document.querySelector('[data-login-map]'));

// The back button can restore this page from memory after logging in: reset the form.
window.addEventListener('pageshow', (event) => {
    if (event.persisted) {
        setBusy(submitButton, false);
        form.elements.password.value = '';
    }
});