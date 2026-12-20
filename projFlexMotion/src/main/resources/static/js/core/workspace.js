/**
 * Shared behaviour of the account and staff pages that show REST API data in sections and
 * tables: loading behind a login, error messages and table building.
 */
import { ApiError } from './api.js';
import { auth } from './auth.js';
import { setBusy } from './ui.js';

const LOCALE = 'en-GB';
const CURRENCY = 'EUR';
const EMPTY_VALUE = '—';

const dateTime = new Intl.DateTimeFormat(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
const money = new Intl.NumberFormat(LOCALE, { style: 'currency', currency: CURRENCY });

export function formatDate(value) {
    return value ? dateTime.format(new Date(value)) : EMPTY_VALUE;
}

export function formatMoney(amount) {
    return money.format(Number(amount));
}

export function element(tag, text, className) {
    const node = document.createElement(tag);
    if (text !== undefined && text !== null) {
        node.textContent = text;
    }
    if (className) {
        node.className = className;
    }
    return node;
}

export function badge(text, tone) {
    return element('span', text, tone ? `badge badge--${tone}` : 'badge');
}

/** A table cell holding text and nodes. */
export function cell(...children) {
    const td = document.createElement('td');
    td.append(...children);
    return td;
}

export function row(...cells) {
    const tr = document.createElement('tr');
    tr.append(...cells);
    return tr;
}

/** A small button; label is its accessible name when the text alone is ambiguous. */
export function actionButton(text, label, onClick, tone = 'ghost') {
    const button = element('button', text, `btn btn--${tone} btn--sm`);
    button.type = 'button';
    if (label) {
        button.setAttribute('aria-label', label);
    }
    button.addEventListener('click', () => onClick(button));
    return button;
}

/** A table whose caption (read by screen readers only) is its accessible name. */
export function dataTable(caption, columns, rows) {
    const table = document.createElement('table');
    table.append(element('caption', caption, 'sr-only'));
    const head = document.createElement('tr');
    columns.forEach((column) => {
        const th = element('th', column);
        th.scope = 'col';
        head.append(th);
    });
    table.createTHead().append(head);
    table.createTBody().append(...rows);
    return table;
}

/** Fills the box with a table of the items, or with the empty text when there are none. */
export function renderTable(box, items, { empty, caption, columns, toRow }) {
    box.replaceChildren(items.length
        ? dataTable(caption, columns, items.map(toRow))
        : element('p', empty, 'workspace-empty'));
    box.setAttribute('aria-busy', 'false');
}

/** The message for a failed request, or null after sending an expired login to log in again. */
export function errorMessage(error, fallback) {
    if (error instanceof ApiError && error.isUnauthorized) {
        auth.redirectToLogin('expired');
        return null;
    }
    return error instanceof ApiError ? error.message : fallback;
}

/** Shows the message in an inline alert (role="alert"); a null message changes nothing. */
export function showError(alert, message) {
    if (message) {
        alert.textContent = message;
        alert.hidden = false;
    }
}

/**
 * Runs request() with the button busy. Its result goes to onDone; a failure is shown in the
 * alert, or returned when there is none.
 */
export async function submitWith(button, alert, request, onDone, fallback) {
    setBusy(button, true);
    if (alert) {
        alert.hidden = true;
    }
    try {
        await onDone(await request());
        return null;
    } catch (error) {
        const message = errorMessage(error, fallback);
        if (alert) {
            showError(alert, message);
        }
        return message;
    } finally {
        setBusy(button, false);
    }
}

/**
 * The page's load: it needs a login, a 403 hides the content and shows the page's own message,
 * any other error keeps what is on screen and offers to try again. Returns the load function.
 */
export function createLoader({ content, load, forbidden, failed }) {
    const loadError = document.querySelector('[data-load-error]');
    const loadErrorText = document.querySelector('[data-load-error-text]');
    const retryButton = document.querySelector('[data-retry]');

    const showLoadError = (message, canRetry) => {
        loadErrorText.textContent = message;
        retryButton.hidden = !canRetry;
        loadError.hidden = false;
    };

    async function run() {
        if (!auth.isLoggedIn()) {
            auth.redirectToLogin('required');
            return;
        }
        loadError.hidden = true;
        try {
            await load();
            content.hidden = false;
        } catch (error) {
            if (error instanceof ApiError && error.isForbidden) {
                content.hidden = true;
                showLoadError(forbidden, false);
                return;
            }
            const message = errorMessage(error, failed);
            if (message) {
                showLoadError(message, true);
            }
        }
    }

    retryButton.addEventListener('click', run);
    auth.onChange((user) => {
        if (!user) {
            auth.redirectToLogin('required');
        }
    });
    return run;
}