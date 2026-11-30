import { ApiError, api } from '../core/api.js';
import { pop, shake } from '../core/motion.js';
import { setBusy } from '../core/ui.js';

const TOKEN_PARAM = 'token';
const MISSING_TOKEN_MESSAGE = 'This link is not complete. Open the link in the email again.';
const CONFIRM_FAILED_MESSAGE = 'We could not confirm your email. Please try again.';

const form = document.querySelector('[data-confirm-form]');
const submitButton = form.querySelector('[type="submit"]');
const errorAlert = form.querySelector('[data-confirm-error]');
const done = document.querySelector('[data-confirm-done]');

// The one-time token stays in memory only: it is removed from the address bar and history.
const token = new URLSearchParams(window.location.search).get(TOKEN_PARAM);
if (token) {
    window.history.replaceState(null, '', window.location.pathname);
}

function showError(message) {
    errorAlert.textContent = message;
    errorAlert.hidden = false;
    shake(form);
}

/** BR2: the token is sent once, when the user presses the button. */
async function confirmEmail(event) {
    event.preventDefault();
    errorAlert.hidden = true;
    if (!token) {
        showError(MISSING_TOKEN_MESSAGE);
        return;
    }
    setBusy(submitButton, true);
    try {
        await api.post('/auth/confirm-email', { token }, { anonymous: true });
        form.hidden = true;
        done.hidden = false;
        done.focus();
        pop(done);
    } catch (error) {
        setBusy(submitButton, false);
        // 400: the link is unknown or was already used; the API message says so.
        showError(error instanceof ApiError ? error.message : CONFIRM_FAILED_MESSAGE);
    }
}

form.addEventListener('submit', confirmEmail);