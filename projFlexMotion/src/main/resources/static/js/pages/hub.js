import { ApiError, api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { closeDialog, initDialog, openDialog } from '../core/dialog.js';
import { enterPage } from '../core/motion.js';
import { setBusy, toast } from '../core/ui.js';

/** The page asks the API again this often while it is visible (display only). */
const REFRESH_INTERVAL_MS = 60000;
const LOCALE = 'en-GB';
const FAULTY = 'FAULTY';

const clockTime = new Intl.DateTimeFormat(LOCALE, { timeStyle: 'short' });

/** An overdue pick-up is a passenger who can be marked as no-show (BR22). */
const KINDS = {
    PICK_UP: { label: 'Pick-up', tone: 'ink', action: 'Record hand-over', overdue: 'Not arrived' },
    RETURN: { label: 'Return', tone: 'sand', action: 'Record return', overdue: 'Overdue' },
};
const VEHICLE_TYPES = {
    WHEELCHAIR_BIKE: 'Wheelchair bike',
    HANDBIKE: 'Handbike',
    ADAPTED_TRICYCLE: 'Adapted tricycle',
};

const MESSAGES = {
    loadFailed: 'We could not load the hub agenda.',
    forbidden: 'This page is for hub technicians. Your account cannot see it.',
    empty: 'Nothing is planned at your hubs for the rest of today.',
    noNeeds: 'None given',
    usesWheelchair: 'uses a wheelchair',
    lowBattery: 'Low battery',
    updated: (when) => `Updated at ${when}`,
    route: (booking) => `${booking.pickupHub} → ${booking.returnHub} · `
            + `${clockTime.format(new Date(booking.startsAt))}–`
            + `${clockTime.format(new Date(booking.endsAt))}`,
    started: (code) => `${code} handed over. Have a good ride!`,
    returned: (code) => `Return of ${code} recorded.`,
    returnedLate: (code) => `Return of ${code} recorded as late.`,
    toMaintenance: (code) => `${code} sent to maintenance with a ticket.`,
    noShow: (code) => `Booking of ${code} marked as no-show. The vehicle is free again.`,
};

const updated = document.querySelector('[data-updated]');
const refreshButton = document.querySelector('[data-refresh]');
const loadError = document.querySelector('[data-load-error]');
const loadErrorText = document.querySelector('[data-load-error-text]');
const retryButton = document.querySelector('[data-retry]');
const agendaList = document.querySelector('[data-agenda]');
const entryTemplate = document.querySelector('[data-entry-template]');
const returnDialog = document.querySelector('[data-return-dialog]');
const returnForm = document.querySelector('[data-return-form]');
const returnHub = document.querySelector('[data-return-hub]');
const returnCode = document.querySelector('[data-return-code]');
const returnError = document.querySelector('[data-return-error]');
const returnConfirm = document.querySelector('[data-return-confirm]');
const noteField = document.querySelector('[data-note-field]');
const noteInput = returnForm.elements.note;
const noShowDialog = document.querySelector('[data-no-show-dialog]');
const noShowForm = document.querySelector('[data-no-show-form]');
const noShowHub = document.querySelector('[data-no-show-hub]');
const noShowPassenger = document.querySelector('[data-no-show-passenger]');
const noShowCode = document.querySelector('[data-no-show-code]');
const noShowTime = document.querySelector('[data-no-show-time]');
const noShowError = document.querySelector('[data-no-show-error]');
const noShowConfirm = document.querySelector('[data-no-show-confirm]');

let refreshTimer = null;
let loaded = false;
let returning = null;
let missed = null;

/* ---------- Rendering ---------- */

function setField(root, field, text) {
    root.querySelector(`[data-field="${field}"]`).textContent = text;
}

/** BR4: a low battery is shown with words and colour, never colour alone. */
function batteryMeter(booking) {
    const meter = document.createElement('span');
    meter.className = booking.lowBattery ? 'battery battery--low' : 'battery';
    meter.style.setProperty('--level', String(booking.batteryLevel));
    const track = document.createElement('span');
    track.className = 'battery__track';
    track.setAttribute('aria-hidden', 'true');
    const fill = document.createElement('span');
    fill.className = 'battery__fill';
    track.append(fill);
    meter.append(track, `${booking.batteryLevel}%`);
    if (!booking.lowBattery) {
        return [meter];
    }
    const badge = document.createElement('span');
    badge.className = 'badge badge--danger';
    badge.textContent = MESSAGES.lowBattery;
    return [meter, ' ', badge];
}

function entryCard(entry) {
    const { booking } = entry;
    const kind = KINDS[entry.kind];
    const card = entryTemplate.content.firstElementChild.cloneNode(true);
    const time = card.querySelector('[data-field="time"]');
    time.dateTime = entry.time;
    time.textContent = clockTime.format(new Date(entry.time));
    const kindBadge = card.querySelector('[data-field="kind"]');
    kindBadge.textContent = kind.label;
    kindBadge.classList.add(`badge--${kind.tone}`);
    const overdue = card.querySelector('[data-field="overdue"]');
    overdue.textContent = kind.overdue;
    overdue.hidden = !entry.overdue;
    card.classList.toggle('is-overdue', entry.overdue);
    setField(card, 'code', booking.vehicleCode);
    setField(card, 'type', VEHICLE_TYPES[booking.vehicleType] ?? booking.vehicleType);
    setField(card, 'route', MESSAGES.route(booking));
    card.querySelector('[data-field="battery"]').append(...batteryMeter(booking));
    setField(card, 'passenger', booking.usesWheelchair
        ? `${booking.passengerName}, ${MESSAGES.usesWheelchair}` : booking.passengerName);
    setField(card, 'needs', booking.supportNeeds.length
        ? booking.supportNeeds.join(', ') : MESSAGES.noNeeds);
    if (booking.notes) {
        setField(card, 'notes', booking.notes);
        card.querySelector('[data-field="notes-row"]').hidden = false;
    }
    const action = card.querySelector('[data-action]');
    action.textContent = kind.action;
    action.addEventListener('click', () => (entry.kind === 'PICK_UP'
        ? recordStart(booking, action) : openReturn(booking)));
    if (entry.kind === 'PICK_UP' && entry.overdue) {
        const noShow = card.querySelector('[data-no-show]');
        noShow.hidden = false;
        noShow.addEventListener('click', () => openNoShow(booking));
    }
    return card;
}

function render(agenda) {
    if (!agenda.length) {
        const empty = document.createElement('li');
        empty.className = 'hub-empty';
        empty.textContent = MESSAGES.empty;
        agendaList.replaceChildren(empty);
        return;
    }
    agendaList.replaceChildren(...agenda.map(entryCard));
}

/* ---------- Actions ---------- */

async function recordStart(booking, button) {
    setBusy(button, true);
    try {
        await api.post(`/operator/hub/bookings/${booking.id}/start`);
        toast(MESSAGES.started(booking.vehicleCode), { tone: 'success' });
        await loadAgenda();
    } catch (error) {
        handleActionError(error);
    } finally {
        setBusy(button, false);
    }
}

function openReturn(booking) {
    returning = booking;
    returnForm.reset();
    noteField.hidden = true;
    returnError.hidden = true;
    returnHub.textContent = booking.returnHub;
    returnCode.textContent = booking.vehicleCode;
    openDialog(returnDialog);
}

function returnMessage(result, condition) {
    if (condition === FAULTY) {
        return MESSAGES.toMaintenance(result.vehicleCode);
    }
    return result.late ? MESSAGES.returnedLate(result.vehicleCode)
        : MESSAGES.returned(result.vehicleCode);
}

async function recordReturn(event) {
    event.preventDefault();
    const condition = returnForm.elements.condition.value;
    const note = condition === FAULTY ? noteInput.value.trim() : '';
    setBusy(returnConfirm, true);
    returnError.hidden = true;
    try {
        const result = await api.post(`/operator/hub/bookings/${returning.id}/return`,
                { condition, note: note || null });
        closeDialog(returnDialog);
        toast(returnMessage(result, condition), { tone: 'success' });
        await loadAgenda();
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        returnError.textContent = error instanceof ApiError ? error.message
            : MESSAGES.loadFailed;
        returnError.hidden = false;
    } finally {
        setBusy(returnConfirm, false);
    }
}

function openNoShow(booking) {
    missed = booking;
    noShowError.hidden = true;
    noShowHub.textContent = booking.pickupHub;
    noShowPassenger.textContent = booking.passengerName;
    noShowCode.textContent = booking.vehicleCode;
    noShowTime.textContent = clockTime.format(new Date(booking.startsAt));
    openDialog(noShowDialog);
}

/** BR22: 409 when the 30 minutes have not passed yet or the passenger has arrived. */
async function markNoShow(event) {
    event.preventDefault();
    setBusy(noShowConfirm, true);
    noShowError.hidden = true;
    try {
        const result = await api.post(`/operator/hub/bookings/${missed.id}/no-show`);
        closeDialog(noShowDialog);
        toast(MESSAGES.noShow(result.vehicleCode), { tone: 'success' });
        await loadAgenda();
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        noShowError.textContent = error instanceof ApiError ? error.message
            : MESSAGES.loadFailed;
        noShowError.hidden = false;
    } finally {
        setBusy(noShowConfirm, false);
    }
}

function handleActionError(error) {
    if (error instanceof ApiError && error.isUnauthorized) {
        auth.redirectToLogin('expired');
        return;
    }
    // 403 (another hub) and 409 (another day, vehicle not available) explain themselves.
    toast(error instanceof ApiError ? error.message : MESSAGES.loadFailed, { tone: 'error' });
}

/* ---------- Loading ---------- */

function scheduleRefresh() {
    window.clearTimeout(refreshTimer);
    if (!document.hidden) {
        refreshTimer = window.setTimeout(loadAgenda, REFRESH_INTERVAL_MS);
    }
}

function showError(message, { canRetry }) {
    loadErrorText.textContent = message;
    retryButton.hidden = !canRetry;
    loadError.hidden = false;
}

async function loadAgenda() {
    if (!auth.isLoggedIn()) {
        auth.redirectToLogin('required');
        return;
    }
    window.clearTimeout(refreshTimer);
    loadError.hidden = true;
    agendaList.setAttribute('aria-busy', 'true');
    setBusy(refreshButton, true);
    try {
        render(await api.get('/operator/hub/agenda'));
        agendaList.hidden = false;
        updated.textContent = MESSAGES.updated(clockTime.format(new Date()));
        if (!loaded) {
            agendaList.querySelectorAll('.hub-entry').forEach((card) => {
                card.dataset.animate = 'enter';
            });
            enterPage(agendaList);
            loaded = true;
        }
        scheduleRefresh();
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        if (error instanceof ApiError && error.isForbidden) {
            agendaList.hidden = true;
            showError(MESSAGES.forbidden, { canRetry: false });
            return;
        }
        // Keep what is on screen from the last successful load, if any.
        showError(error instanceof ApiError ? error.message : MESSAGES.loadFailed,
                { canRetry: true });
    } finally {
        agendaList.setAttribute('aria-busy', 'false');
        setBusy(refreshButton, false);
    }
}

initDialog(returnDialog);
returnForm.addEventListener('change', (event) => {
    if (event.target.name === 'condition') {
        noteField.hidden = event.target.value !== FAULTY;
    }
});
returnForm.addEventListener('submit', recordReturn);
initDialog(noShowDialog);
noShowForm.addEventListener('submit', markNoShow);
refreshButton.addEventListener('click', loadAgenda);
retryButton.addEventListener('click', loadAgenda);
document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
        window.clearTimeout(refreshTimer);
    } else {
        loadAgenda();
    }
});
auth.onChange((user) => {
    if (!user) {
        auth.redirectToLogin('required');
    }
});

loadAgenda();