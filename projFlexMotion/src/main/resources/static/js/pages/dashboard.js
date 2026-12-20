import { ApiError, api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { closeDialog, initDialog, openDialog } from '../core/dialog.js';
import { checkRequired, clearErrorsOnInput, clearFieldError } from '../core/forms.js';
import { setBusy, toast } from '../core/ui.js';

/** While a trip is in progress the page asks the API again this often (display only). */
const REFRESH_INTERVAL_MS = 30000;
/** BR12: when the report button is offered (display only, the API checks the real limit). */
const DAMAGE_REPORT_WINDOW_MS = 5 * 60 * 1000;
/** The API returns amounts in euros, the currency of the payment sandbox. */
const CURRENCY = 'EUR';
const LOCALE = 'en-GB';
const EMPTY_VALUE = '—';

const money = new Intl.NumberFormat(LOCALE, { style: 'currency', currency: CURRENCY });
const dateTime = new Intl.DateTimeFormat(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
const timeOnly = new Intl.DateTimeFormat(LOCALE, { timeStyle: 'short' });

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
const BOOKING_STATUS = {
    CONFIRMED: 'Confirmed',
    IN_PROGRESS: 'In progress',
    COMPLETED: 'Completed',
    NO_SHOW: 'No-show',
    CANCELLED: 'Cancelled',
};
const VEHICLE_TYPE = {
    WHEELCHAIR_BIKE: 'Wheelchair bike',
    HANDBIKE: 'Handbike',
    ADAPTED_TRICYCLE: 'Adapted tricycle',
};
const TRIP_COLUMNS = ['Ended', 'E-bike', 'Station', 'Minutes', 'Unlock fee', 'Reservation fee',
    'Overtime', 'Deposit', 'Fines', 'Total'];
const RESERVATION_COLUMNS = ['Reserved', 'E-bike', 'Status', 'Fee'];
const BOOKING_COLUMNS = ['When', 'Vehicle', 'Pick-up and return', 'Status', 'Price'];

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
    noBookings: 'You have no accessible bookings yet.',
    bookingsCaption: 'Your accessible bookings, latest first',
    moved: (from) => `Moved from ${from}: that vehicle became unavailable.`,
    cancelled: (at) => `Cancelled on ${at}: the vehicle became unavailable and no other of the `
            + 'same type was free.',
    hubs: (pickup, ret) => (pickup === ret ? pickup : `${pickup} to ${ret}`),
    refunded: 'Refunded',
    refundPending: 'Refund pending',
    notCharged: 'Not charged',
    heldUntil: (time) => `Held for you until ${time}`,
    unlock: 'Unlock',
    unlockLabel: (code) => `Unlock ${code}`,
    unlockSent: (code) => `Unlock sent to ${code}. Your trip starts when the lock opens.`,
    actionFailed: 'Something went wrong. Please try again.',
    reportDamage: 'Report damage',
    reportLabel: (code) => `Report damage on ${code}`,
    describeDamage: 'Describe what is damaged.',
    reported: (code) => `Thank you. Your damage report on ${code} was sent to the workshop.`,
};

const loadError = document.querySelector('[data-load-error]');
const loadErrorText = document.querySelector('[data-load-error-text]');
const retryButton = document.querySelector('[data-retry]');
const refreshButton = document.querySelector('[data-refresh]');
const owed = document.querySelector('[data-owed]');
const activeBox = document.querySelector('[data-active]');
const tripsBox = document.querySelector('[data-trips]');
const reservationsBox = document.querySelector('[data-reservations]');
const bookingsBox = document.querySelector('[data-bookings]');
const activeTemplate = document.querySelector('[data-active-template]');

const damageDialog = document.querySelector('[data-damage-dialog]');
const damageForm = document.querySelector('[data-damage-form]');
const damageCode = document.querySelector('[data-damage-code]');
const damageError = document.querySelector('[data-damage-error]');
const damageConfirm = document.querySelector('[data-damage-confirm]');
const damageDescription = damageForm.elements.description;

/** Trips reported from this page, so the same damage is not sent twice. */
const reportedTrips = new Set();
let refreshTimer = null;
let damagedTrip = null;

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

function rowButton(text, label, onClick) {
    const button = element('button', text, 'btn btn--ghost btn--sm dashboard-row-action');
    button.type = 'button';
    button.setAttribute('aria-label', label);
    button.addEventListener('click', () => onClick(button));
    return button;
}

/* ---------- Damage report (US-20) ---------- */

/** BR12: up to 5 minutes after the given moment (the unlock or the end of the trip). */
function canReportDamage(trip, since) {
    return Boolean(since) && !reportedTrips.has(trip.id)
            && Date.now() - Date.parse(since) <= DAMAGE_REPORT_WINDOW_MS;
}

function openDamageReport(trip) {
    damagedTrip = trip;
    damageCode.textContent = trip.vehicleCode;
    damageForm.reset();
    clearFieldError(damageDescription);
    damageError.hidden = true;
    openDialog(damageDialog);
}

async function sendDamageReport(event) {
    event.preventDefault();
    if (checkRequired(damageForm, { description: MESSAGES.describeDamage }).length) {
        damageDescription.focus();
        return;
    }
    damageError.hidden = true;
    setBusy(damageConfirm, true);
    try {
        await api.post(`/trips/${damagedTrip.id}/damage-reports`,
                { description: damageDescription.value.trim() });
        reportedTrips.add(damagedTrip.id);
        closeDialog(damageDialog);
        toast(MESSAGES.reported(damagedTrip.vehicleCode), { tone: 'success' });
        loadDashboard();
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        // 409: the 5 minutes have passed (BR12).
        damageError.textContent = error instanceof ApiError ? error.message
            : MESSAGES.actionFailed;
        damageError.hidden = false;
    } finally {
        setBusy(damageConfirm, false);
    }
}

/* ---------- Unlock of a reserved e-bike (US-11) ---------- */

async function unlockReserved(reservation, button) {
    setBusy(button, true);
    try {
        await api.post('/trips', { vehicleCode: reservation.vehicleCode });
        toast(MESSAGES.unlockSent(reservation.vehicleCode), { tone: 'success' });
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        toast(error instanceof ApiError ? error.message : MESSAGES.actionFailed,
                { tone: 'error' });
    }
    // Redraws the row: the reservation was used, or it ended in the meantime (BR5).
    loadDashboard();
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
    const report = card.querySelector('[data-report]');
    report.hidden = !canReportDamage(trip, trip.startedAt);
    report.addEventListener('click', () => openDamageReport(trip));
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

/** A cell holds text, or text followed by a note or a badge (strings and nodes). */
function cell(content) {
    const td = document.createElement('td');
    td.append(...[content].flat());
    return td;
}

function row(cells, pendingAmount) {
    const tr = document.createElement('tr');
    tr.append(...cells.map(cell));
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
    const ended = formatDate(trip.endedAt);
    return row([
        canReportDamage(trip, trip.endedAt)
            ? [ended, rowButton(MESSAGES.reportDamage, MESSAGES.reportLabel(trip.vehicleCode),
                    () => openDamageReport(trip))]
            : ended,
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

/* ---------- BR23: what changed and why, in words next to it ---------- */

function withNote(text, noteText) {
    return noteText ? [text, element('span', noteText, 'dashboard-note')] : text;
}

function movedNote(item) {
    return item.reallocatedFrom ? MESSAGES.moved(item.reallocatedFrom) : null;
}

function cancelledNote(item) {
    return item.status === 'CANCELLED' && item.reallocatedAt
        ? MESSAGES.cancelled(formatDate(item.reallocatedAt))
        : null;
}

function markChanged(tr, item) {
    if (item.reallocatedAt) {
        tr.classList.add('is-changed');
    }
    return tr;
}

/** BR5: an e-bike on hold shows until when, and is unlocked from here. */
function reservationStatus(reservation) {
    const status = RESERVATION_STATUS[reservation.status] ?? reservation.status;
    if (reservation.status !== 'ACTIVE') {
        return withNote(status, cancelledNote(reservation));
    }
    const until = timeOnly.format(new Date(reservation.expiresAt));
    return [withNote(status, MESSAGES.heldUntil(until)),
        rowButton(MESSAGES.unlock, MESSAGES.unlockLabel(reservation.vehicleCode),
                (button) => unlockReserved(reservation, button))].flat();
}

function reservationRow(reservation) {
    // BR23: a cancelled reservation's fee is never charged (BR6 is for expired ones only).
    const fee = reservation.status === 'CANCELLED'
        ? MESSAGES.notCharged
        : formatMoney(reservation.fee);
    return markChanged(row([
        formatDate(reservation.createdAt),
        withNote(reservation.vehicleCode, movedNote(reservation)),
        reservationStatus(reservation),
        fee,
    ], reservation.pending ? reservation.pendingAmount : null), reservation);
}

/* ---------- Accessible bookings ---------- */

/** BR23: the fixed price, and whether it was given back after a cancellation. */
function priceCell(summary) {
    const price = formatMoney(summary.booking.price);
    if (summary.refundPending) {
        return [price, ' ', element('span', MESSAGES.refundPending, 'badge badge--sand')];
    }
    return summary.paymentStatus === 'REFUNDED' ? `${price} · ${MESSAGES.refunded}` : price;
}

function bookingRow(summary) {
    const { booking } = summary;
    const vehicle = `${booking.vehicleCode} · `
            + `${VEHICLE_TYPE[booking.vehicleType] ?? booking.vehicleType}`;
    return markChanged(row([
        `${formatDate(booking.startsAt)} – ${timeOnly.format(new Date(booking.endsAt))}`,
        withNote(vehicle, movedNote(booking)),
        MESSAGES.hubs(booking.pickupHub, booking.returnHub),
        withNote(BOOKING_STATUS[booking.status] ?? booking.status, cancelledNote(booking)),
        priceCell(summary),
    ], null), booking);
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
    [activeBox, tripsBox, reservationsBox, bookingsBox].forEach((box) => {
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
        const [active, trips, reservations, bookings] = await Promise.all([
            api.get('/trips/active'),
            api.get('/trips'),
            api.get('/reservations'),
            api.get('/accessible-bookings'),
        ]);
        renderActive(active);
        renderList(tripsBox, trips, MESSAGES.noTrips, MESSAGES.tripsCaption, TRIP_COLUMNS,
                tripRow);
        renderList(reservationsBox, reservations, MESSAGES.noReservations,
                MESSAGES.reservationsCaption, RESERVATION_COLUMNS, reservationRow);
        renderList(bookingsBox, bookings, MESSAGES.noBookings, MESSAGES.bookingsCaption,
                BOOKING_COLUMNS, bookingRow);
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

initDialog(damageDialog);
clearErrorsOnInput(damageForm);
damageForm.addEventListener('submit', sendDamageReport);    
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
