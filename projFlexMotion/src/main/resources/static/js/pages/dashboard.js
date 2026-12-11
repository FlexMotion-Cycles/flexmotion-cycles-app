import { ApiError, api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { setBusy } from '../core/ui.js';

/** While a trip is in progress the page asks the API again this often (display only). */
const REFRESH_INTERVAL_MS = 30000;
/** The API returns amounts in euros, the currency of the payment sandbox. */
const CURRENCY = 'EUR';
const LOCALE = 'en-GB';
const EMPTY_VALUE = '—';

const money = new Intl.NumberFormat(LOCALE, { style: 'currency', currency: CURRENCY });
const dateTime = new Intl.DateTimeFormat(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });

const TRIP_STATUS = { UNLOCK_REQUESTED: 'Unlocking', ACTIVE: 'Riding' };
const RESERVATION_STATUS = {
    ACTIVE: 'Holding',
    FULFILLED: 'Used',
    EXPIRED: 'Expired',
    CANCELLED: 'Cancelled',
};
const DEPOSIT_STATUS = {
    PENDING: 'Requested',
    AUTHORIZED: 'Held',
    RELEASED: 'Released',
    CAPTURED: 'Taken',
    DECLINED: 'Declined',
    REFUNDED: 'Refunded',
};
const TRIP_COLUMNS = ['Ended', 'E-bike', 'Station', 'Minutes', 'Unlock fee', 'Reservation fee',
    'Overtime', 'Deposit', 'Fines', 'Total'];
const RESERVATION_COLUMNS = ['Reserved', 'E-bike', 'Status', 'Fee'];

const MESSAGES = {
    loadFailed: 'We could not load your dashboard.',
    noActiveTrip: 'You have no trip in progress.',
    waitingForLock: 'When the lock opens',
    noTrips: 'You have no past trips yet.',
    noReservations: 'You have no reservations yet.',
    tripsCaption: 'Your past trips, newest first',
    reservationsCaption: 'Your reservations, newest first',
    pending: (amount) => `${amount} pending`,
    fined: (amount) => `You were fined ${amount} (fine and recovery cost) for locking outside `
            + 'a dock and its overflow zone. Your trip is still running: lock the e-bike at a '
            + 'dock to end it.',
    overflowZone: (station) => `${station} · overflow zone`,
    owed: (amount) => `You have ${amount} in pending payments. New trips and reservations `
            + 'are refused until you settle them.',
};

const loadError = document.querySelector('[data-load-error]');
const loadErrorText = document.querySelector('[data-load-error-text]');
const retryButton = document.querySelector('[data-retry]');
const refreshButton = document.querySelector('[data-refresh]');
const owed = document.querySelector('[data-owed]');
const activeBox = document.querySelector('[data-active]');
const tripsBox = document.querySelector('[data-trips]');
const reservationsBox = document.querySelector('[data-reservations]');
const activeTemplate = document.querySelector('[data-active-template]');

let refreshTimer = null;

/* ---------- Formatting ---------- */

function formatMoney(value) {
    return value === null || value === undefined ? EMPTY_VALUE : money.format(Number(value));
}

function formatDate(value) {
    return value ? dateTime.format(new Date(value)) : EMPTY_VALUE;
}

function element(tag, text, className) {
    const node = document.createElement(tag);
    if (text !== undefined) {
        node.textContent = text;
    }
    if (className) {
        node.className = className;
    }
    return node;
}

function setField(root, field, text) {
    root.querySelector(`[data-field="${field}"]`).textContent = text;
}

/** BR8: what is owed is shown with colour and words, never colour alone. */
function pendingBadge(amount) {
    return element('span', MESSAGES.pending(formatMoney(amount)), 'badge badge--danger');
}

/* ---------- Trip in progress ---------- */

function renderActive(trip) {
    if (!trip) {
        const link = element('a', 'Find an e-bike', 'btn btn--primary btn--sm');
        link.href = '/stations';
        const empty = element('div', undefined, 'dashboard-empty');
        empty.append(element('p', MESSAGES.noActiveTrip), link);
        activeBox.replaceChildren(empty);
        return;
    }
    const card = activeTemplate.content.firstElementChild.cloneNode(true);
    const cost = trip.runningCost;
    setField(card, 'code', trip.vehicleCode);
    setField(card, 'status', TRIP_STATUS[trip.status] ?? trip.status);
    setField(card, 'started', trip.startedAt ? formatDate(trip.startedAt) : MESSAGES.waitingForLock);
    setField(card, 'minutes', cost ? String(cost.billedMinutes) : EMPTY_VALUE);
    setField(card, 'overtime', cost ? `${cost.overtimeMinutes} min` : EMPTY_VALUE);
    setField(card, 'cost', cost ? formatMoney(cost.total) : EMPTY_VALUE);
    // BR10: the fine is shown in words while the trip keeps running.
    const fined = Number(trip.fines) > 0;
    setField(card, 'fine', fined ? MESSAGES.fined(formatMoney(trip.fines)) : '');
    card.querySelector('[data-field="fine"]').hidden = !fined;
    activeBox.replaceChildren(card);
}

/* ---------- Tables ---------- */

function table(caption, columns, rows) {
    const result = element('table', undefined, 'dashboard-table__table');
    result.append(element('caption', caption, 'sr-only'));
    const head = document.createElement('tr');
    columns.forEach((column) => {
        const th = element('th', column);
        th.scope = 'col';
        head.append(th);
    });
    result.createTHead().append(head);
    result.createTBody().append(...rows);
    return result;
}

function row(cells, pendingAmount) {
    const tr = document.createElement('tr');
    tr.append(...cells.map((text) => element('td', text)));
    if (pendingAmount !== null) {
        tr.classList.add('is-pending');
        tr.lastElementChild.append(' ', pendingBadge(pendingAmount));
    }
    return tr;
}

function tripRow(trip) {
    const { cost } = trip;
    const deposit = trip.depositStatus
        ? `${formatMoney(trip.depositAmount)} · ${DEPOSIT_STATUS[trip.depositStatus]
                ?? trip.depositStatus}`
        : EMPTY_VALUE;
    return row([
        formatDate(trip.endedAt),
        trip.vehicleCode,
        trip.endedInOverflow ? MESSAGES.overflowZone(trip.endStationName) : trip.endStationName,
        String(cost.billedMinutes),
        formatMoney(cost.unlockFee),
        formatMoney(cost.reservationFee),
        `${cost.overtimeMinutes} min · ${formatMoney(cost.overtimeCost)}`,
        deposit,
        formatMoney(trip.fines),
        formatMoney(cost.total),
    ], trip.pending ? trip.pendingAmount : null);
}

function reservationRow(reservation) {
    return row([
        formatDate(reservation.createdAt),
        reservation.vehicleCode,
        RESERVATION_STATUS[reservation.status] ?? reservation.status,
        formatMoney(reservation.fee),
    ], reservation.pending ? reservation.pendingAmount : null);
}

function renderList(box, items, emptyText, caption, columns, toRow) {
    box.replaceChildren(items.length
        ? table(caption, columns, items.map(toRow))
        : element('p', emptyText, 'dashboard-empty'));
}

/** BR8: the total still owed, from the trips and reservations marked pending. */
function renderOwed(trips, reservations) {
    const cents = [...trips, ...reservations]
            .filter((item) => item.pending)
            .reduce((sum, item) => sum + Math.round(Number(item.pendingAmount) * 100), 0);
    owed.hidden = cents === 0;
    owed.textContent = cents === 0 ? '' : MESSAGES.owed(formatMoney(cents / 100));
}

/* ---------- Loading ---------- */

function setLoading(loading) {
    [activeBox, tripsBox, reservationsBox].forEach((box) => {
        box.setAttribute('aria-busy', String(loading));
    });
    setBusy(refreshButton, loading);
}

/** Only while a trip is in progress and the page is visible, so the running cost moves. */
function scheduleRefresh(activeTrip) {
    window.clearTimeout(refreshTimer);
    if (activeTrip && !document.hidden) {
        refreshTimer = window.setTimeout(loadDashboard, REFRESH_INTERVAL_MS);
    }
}

async function loadDashboard() {
    if (!auth.isLoggedIn()) {
        auth.redirectToLogin('required');
        return;
    }
    loadError.hidden = true;
    setLoading(true);
    try {
        const [active, trips, reservations] = await Promise.all([
            api.get('/trips/active'),
            api.get('/trips'),
            api.get('/reservations'),
        ]);
        renderActive(active);
        renderList(tripsBox, trips, MESSAGES.noTrips, MESSAGES.tripsCaption, TRIP_COLUMNS,
                tripRow);
        renderList(reservationsBox, reservations, MESSAGES.noReservations,
                MESSAGES.reservationsCaption, RESERVATION_COLUMNS, reservationRow);
        renderOwed(trips, reservations);
        scheduleRefresh(active);
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        loadErrorText.textContent = error instanceof ApiError ? error.message : MESSAGES.loadFailed;
        loadError.hidden = false;
    } finally {
        setLoading(false);
    }
}

refreshButton.addEventListener('click', loadDashboard);
retryButton.addEventListener('click', loadDashboard);
document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
        window.clearTimeout(refreshTimer);
    } else {
        loadDashboard();
    }
});
auth.onChange((user) => {
    if (!user) {
        auth.redirectToLogin('required');
    }
});

loadDashboard();
