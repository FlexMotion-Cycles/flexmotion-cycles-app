import { ApiError, api } from '../core/api.js';
import {
    checkRequired,
    clearErrorsOnInput,
    initCapsLockHint,
    initPasswordToggle,
    setFieldError,
} from '../core/forms.js';
import { pop, shake } from '../core/motion.js';
import { setBusy } from '../core/ui.js';

/** US-01: the password has at least 8 characters (the API checks it too). */
const PASSWORD_MIN_LENGTH = 8;

const REQUIRED_MESSAGES = {
    name: 'Enter your full name.',
    email: 'Enter your email.',
    birthDate: 'Enter your date of birth.',
    password: 'Choose a password.',
};

const INVALID_EMAIL_MESSAGE = 'Enter a valid email, like name@example.com.';
const FUTURE_BIRTH_DATE_MESSAGE = 'Enter a date in the past.';
const SHORT_PASSWORD_MESSAGE = `Use at least ${PASSWORD_MIN_LENGTH} characters.`;
const SIGN_UP_FAILED_MESSAGE = 'We could not create your account. Please try again.';

const form = document.querySelector('[data-signup-form]');
const submitButton = form.querySelector('[type="submit"]');
const errorAlert = form.querySelector('[data-signup-error]');
const done = document.querySelector('[data-signup-done]');
const loginSwitch = document.querySelector('[data-signup-switch]');

/** Today's date in the visitor's time zone, as the date input writes it (YYYY-MM-DD). */
function today() {
    const now = new Date();
    const pad = (number) => String(number).padStart(2, '0');
    return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

function showAlert(message) {
    errorAlert.textContent = message;
    errorAlert.hidden = false;
}

/** Quick checks before sending; the API applies the same rules, and BR1 (age), itself. */
function checkFormats() {
    const { email, birthDate, password } = form.elements;
    const invalid = [];
    if (!email.checkValidity()) {
        setFieldError(email, INVALID_EMAIL_MESSAGE);
        invalid.push(email);
    }
    if (birthDate.value >= today()) {
        setFieldError(birthDate, FUTURE_BIRTH_DATE_MESSAGE);
        invalid.push(birthDate);
    }
    if (password.value.length < PASSWORD_MIN_LENGTH) {
        setFieldError(password, SHORT_PASSWORD_MESSAGE);
        invalid.push(password);
    }
    return invalid;
}

function showError(error) {
    if (!(error instanceof ApiError)) {
        showAlert(SIGN_UP_FAILED_MESSAGE);
        return;
    }
    // 409: the email already has an account. Other messages (e.g. under 18, BR1) are general.
    if (error.isConflict) {
        setFieldError(form.elements.email, error.message);
        form.elements.email.focus();
    } else {
        showAlert(error.message);
    }
}

/** The account exists: the form is replaced by what to do next. */
function showDone(user) {
    form.hidden = true;
    loginSwitch.hidden = true;
    done.querySelector('[data-signup-done-message]').textContent =
            `We sent a confirmation link to ${user.email}.`;
    done.hidden = false;
    done.focus();
    pop(done);
}

async function signUp(event) {
    event.preventDefault();
    errorAlert.hidden = true;
    const missing = checkRequired(form, REQUIRED_MESSAGES);
    const invalid = missing.length ? missing : checkFormats();
    if (invalid.length) {
        invalid[0].focus();
        shake(form);
        return;
    }
    const { name, email, birthDate, password } = form.elements;
    setBusy(submitButton, true);
    try {
        const user = await api.post('/auth/signup', {
            name: name.value.trim(),
            email: email.value.trim(),
            birthDate: birthDate.value,
            password: password.value,
        }, { anonymous: true });
        password.value = '';
        showDone(user);
    } catch (error) {
        setBusy(submitButton, false);
        showError(error);
        shake(form);
    }
}

form.elements.birthDate.max = today();
form.addEventListener('submit', signUp);
clearErrorsOnInput(form);
initPasswordToggle(form.querySelector('[data-password-toggle]'));
initCapsLockHint(form.elements.password, form.querySelector('[data-capslock]'));