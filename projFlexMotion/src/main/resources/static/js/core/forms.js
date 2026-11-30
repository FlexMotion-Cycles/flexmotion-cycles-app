const DEFAULT_REQUIRED_MESSAGE = 'Fill in this field.';

function errorElement(input) {
    return document.getElementById(`${input.id}-error`);
}

/** Shows the message under the input and marks the input as invalid. */
export function setFieldError(input, message) {
    input.setAttribute('aria-invalid', 'true');
    const error = errorElement(input);
    if (error) {
        error.textContent = message;
        error.hidden = false;
    }
}

export function clearFieldError(input) {
    input.removeAttribute('aria-invalid');
    const error = errorElement(input);
    if (error) {
        error.hidden = true;
        error.textContent = '';
    }
}

/**
 * Checks the [required] fields of a form. messages maps a field name to its error text.
 * Returns the invalid inputs in page order (empty when the form can be sent).
 */
export function checkRequired(form, messages = {}) {
    const invalid = [];
    form.querySelectorAll('[required]').forEach((input) => {
        if (input.value.trim() === '') {
            setFieldError(input, messages[input.name] ?? DEFAULT_REQUIRED_MESSAGE);
            invalid.push(input);
        } else {
            clearFieldError(input);
        }
    });
    return invalid;
}

/** Removes a field's error as soon as the user changes it. */
export function clearErrorsOnInput(form) {
    form.addEventListener('input', (event) => {
        if (event.target.getAttribute('aria-invalid') === 'true') {
            clearFieldError(event.target);
        }
    });
}

/**
 * "Show / Hide" button for a password input (aria-controls = the input id). The password is
 * hidden again when the form is sent, so the browser never saves it as plain text.
 */
export function initPasswordToggle(button) {
    const input = button && document.getElementById(button.getAttribute('aria-controls'));
    if (!input) {
        return;
    }
    const render = () => {
        const visible = input.type === 'text';
        button.textContent = visible ? 'Hide' : 'Show';
        button.setAttribute('aria-label', visible ? 'Hide password' : 'Show password');
    };
    button.addEventListener('click', () => {
        input.type = input.type === 'password' ? 'text' : 'password';
        render();
    });
    input.form?.addEventListener('submit', () => {
        input.type = 'password';
        render();
    });
    render();
}

/** Shows the hint while Caps Lock is on and the user types in the input. */
export function initCapsLockHint(input, hint) {
    if (!input || !hint) {
        return;
    }
    const update = (event) => {
        hint.hidden = !event.getModifierState?.('CapsLock');
    };
    input.addEventListener('keydown', update);
    input.addEventListener('keyup', update);
    input.addEventListener('blur', () => {
        hint.hidden = true;
    });
}