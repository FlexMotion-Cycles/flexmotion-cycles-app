import { ApiError, api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { closeDialog, initDialog, openDialog } from '../core/dialog.js';
import { checkRequired, clearErrorsOnInput, clearFieldError } from '../core/forms.js';
import { enterPage, shake } from '../core/motion.js';
import { setBusy } from '../core/ui.js';

/** The API returns amounts in euros, the currency of the payment sandbox. */
const CURRENCY = 'EUR';
const LOCALE = 'en-GB';
/** LocalTime comes as HH:mm:ss; the page shows HH:mm. */
const TIME_LENGTH = 5;

const money = new Intl.NumberFormat(LOCALE, { style: 'currency', currency: CURRENCY });
const longDate = new Intl.DateTimeFormat(LOCALE, { dateStyle: 'full', timeZone: 'UTC' });

const TYPE_LABELS = {
    WHEELCHAIR_BIKE: 'Wheelchair bike',
    HANDBIKE: 'Handbike',
    ADAPTED_TRICYCLE: 'Adapted tricycle',
};

const MESSAGES = {
    loadFailed: 'We could not load the accessible hubs.',
    noHubs: 'There are no accessible hubs right now.',
    bookingFailed: 'We could not book this vehicle. Please try again.',
    required: {
        day: 'Choose the day.',
        start: 'Choose the start time.',
        end: 'Choose the end time.',
        returnStationId: 'Choose the return hub.',
    },
    booked: (code, day, start, end, price) =>
        `${code} is booked on ${longDate.format(new Date(day))} from ${start} to ${end}. `
            + `You paid ${money.format(price)}.`,
};

const typeGroup = document.querySelector('[data-types]');
const list = document.querySelector('[data-list]');
const summary = document.querySelector('[data-summary]');
const loadError = document.querySelector('[data-load-error]');
const templates = {
    type: document.querySelector('[data-type-template]'),
    hub: document.querySelector('[data-hub-template]'),
    vehicle: document.querySelector('[data-vehicle-template]'),
};
const dialog = document.querySelector('[data-booking-dialog]');
const form = dialog.querySelector('[data-booking-form]');
const dialogParts = {
    hub: dialog.querySelector('[data-booking-hub]'),
    code: dialog.querySelector('[data-booking-code]'),
    day: form.elements.day,
    start: form.elements.start,
    end: form.elements.end,
    returnHub: form.elements.returnStationId,
    error: dialog.querySelector('[data-booking-error]'),
    success: dialog.querySelector('[data-booking-success]'),
    cancel: dialog.querySelector('[data-booking-cancel]'),
    confirm: dialog.querySelector('[data-booking-confirm]'),
};

const state = { hubs: [], type: '', choice: null, loaded: false, request: null };

/* ---------- Helpers ---------- */

function typeLabel(type) {
    return TYPE_LABELS[type] ?? type;
}

function quantity(value, one, many) {
    return `${value} ${value === 1 ? one : many}`;
}

function setField(root, field, text) {
    root.querySelector(`[data-field="${field}"]`).textContent = text;
}

function hours(hub) {
    const from = hub.technicianFrom.slice(0, TIME_LENGTH);
    const to = hub.technicianTo.slice(0, TIME_LENGTH);
    return `Technician on site ${from}–${to}`;
}

function today() {
    // en-CA formats dates as YYYY-MM-DD, the value of a date input.
    return new Date().toLocaleDateString('en-CA');
}

function showAlert(alert, message) {
    alert.textContent = message;
    alert.hidden = false;
}

/* ---------- Vehicle types (radio group) ---------- */

function createTypeOption({ type, description }) {
    const option = templates.type.content.firstElementChild.cloneNode(true);
    const input = option.querySelector('input');
    const label = option.querySelector('label');
    const text = option.querySelector('p');
    input.id = `type-${type}`;
    input.value = type;
    input.setAttribute('aria-describedby', `type-${type}-text`);
    label.htmlFor = input.id;
    label.textContent = typeLabel(type);
    text.id = `type-${type}-text`;
    text.textContent = description;
    return option;
}

async function loadTypes() {
    try {
        const types = await api.get('/accessible-vehicle-types');
        typeGroup.append(...types.map(createTypeOption));
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
        }
        // Without the types the "All accessible vehicles" option still works.
    }
}

/* ---------- Hubs ---------- */

function createVehicleRow(vehicle) {
    const row = templates.vehicle.content.firstElementChild.cloneNode(true);
    row.dataset.code = vehicle.code;
    setField(row, 'code', vehicle.code);
    setField(row, 'type', typeLabel(vehicle.type));
    row.querySelector('[data-book]').setAttribute('aria-label', `Book ${vehicle.code}`);
    return row;
}

function createHubCard(hub) {
    const card = templates.hub.content.firstElementChild.cloneNode(true);
    card.dataset.hubId = hub.id;
    setField(card, 'name', hub.name);
    setField(card, 'hours', hours(hub));
    card.querySelector('[data-field="step-free"]').hidden = !hub.stepFreeAccess;
    card.querySelector('[data-field="none"]').hidden = hub.availableVehicles.length > 0;
    card.querySelector('[data-vehicles]').append(...hub.availableVehicles.map(createVehicleRow));
    return card;
}

function renderHubs() {
    if (!state.hubs.length) {
        const empty = document.createElement('p');
        empty.className = 'accessible-empty';
        empty.textContent = MESSAGES.noHubs;
        list.replaceChildren(empty);
        summary.textContent = MESSAGES.noHubs;
        return;
    }
    list.replaceChildren(...state.hubs.map(createHubCard));
    const vehicles = state.hubs.reduce((sum, hub) => sum + hub.availableVehicles.length, 0);
    summary.textContent = `${quantity(state.hubs.length, 'hub', 'hubs')} · `
        + `${quantity(vehicles, 'vehicle to book', 'vehicles to book')}`;
    if (!state.loaded) {
        list.querySelectorAll('[data-hub]').forEach((card) => {
            card.dataset.animate = 'enter';
        });
        enterPage(list);
    }
}

async function loadHubs() {
    // A newer filter wins: the answer to an older one is dropped.
    state.request?.abort();
    const request = new AbortController();
    state.request = request;
    loadError.hidden = true;
    list.setAttribute('aria-busy', 'true');
    const query = state.type ? `?type=${encodeURIComponent(state.type)}` : '';
    try {
        state.hubs = await api.get(`/stations/accessible${query}`, { signal: request.signal });
        renderHubs();
        state.loaded = true;
    } catch (error) {
        if (request.signal.aborted) {
            return;
        }
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        loadError.querySelector('[data-load-error-text]').textContent =
                error instanceof ApiError ? error.message : MESSAGES.loadFailed;
        loadError.hidden = false;
        summary.textContent = MESSAGES.loadFailed;
    } finally {
        if (state.request === request) {
            list.setAttribute('aria-busy', 'false');
        }
    }
}

/* ---------- Booking dialog ---------- */

function fillReturnHubs(pickup) {
    const options = state.hubs.map((hub) => {
        const option = document.createElement('option');
        option.value = hub.id;
        option.textContent = `${hub.name} (${hours(hub).toLowerCase()})`;
        option.selected = hub.id === pickup.id;
        return option;
    });
    dialogParts.returnHub.replaceChildren(...options);
}

function resetForm() {
    form.reset();
    [dialogParts.day, dialogParts.start, dialogParts.end, dialogParts.returnHub]
            .forEach(clearFieldError);
    dialogParts.day.min = today();
    dialogParts.error.hidden = true;
    dialogParts.success.hidden = true;
    dialogParts.confirm.hidden = false;
    dialogParts.cancel.textContent = 'Cancel';
    form.querySelectorAll('input, select').forEach((input) => {
        input.disabled = false;
    });
}

function openBooking(button) {
    const code = button.closest('[data-vehicle]').dataset.code;
    const hub = state.hubs.find((candidate) => candidate.availableVehicles
            .some((vehicle) => vehicle.code === code));
    if (!hub) {
        return;
    }
    state.choice = { hub, code };
    resetForm();
    dialogParts.hub.textContent = `${hub.name} · ${hours(hub)}`;
    dialogParts.code.textContent = code;
    fillReturnHubs(hub);
    openDialog(dialog);
}

function showBooked(booking, request) {
    showAlert(dialogParts.success, MESSAGES.booked(booking.vehicleCode, request.day,
            request.start, request.end, booking.price));
    form.querySelectorAll('input, select').forEach((input) => {
        input.disabled = true;
    });
    dialogParts.confirm.hidden = true;
    dialogParts.cancel.textContent = 'Done';
    dialogParts.cancel.focus();
}

async function confirmBooking(event) {
    event.preventDefault();
    dialogParts.error.hidden = true;
    const invalid = checkRequired(form, MESSAGES.required);
    if (invalid.length) {
        invalid[0].focus();
        return;
    }
    const request = {
        vehicleCode: state.choice.code,
        returnStationId: Number(dialogParts.returnHub.value),
        day: dialogParts.day.value,
        start: dialogParts.start.value,
        end: dialogParts.end.value,
    };
    setBusy(dialogParts.confirm, true);
    try {
        showBooked(await api.post('/accessible-bookings', request), request);
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        // 409 (BR20, BR21), 402 (card declined) and 404 carry a message written for the user.
        showAlert(dialogParts.error,
                error instanceof ApiError ? error.message : MESSAGES.bookingFailed);
        shake(dialogParts.error);
    } finally {
        setBusy(dialogParts.confirm, false);
    }
}

/* ---------- Events ---------- */

typeGroup.addEventListener('change', (event) => {
    state.type = event.target.value;
    loadHubs();
});
list.addEventListener('click', (event) => {
    const button = event.target.closest('[data-book]');
    if (button) {
        openBooking(button);
    }
});
loadError.querySelector('[data-retry]').addEventListener('click', loadHubs);
form.addEventListener('submit', confirmBooking);
clearErrorsOnInput(form);
initDialog(dialog);
auth.onChange((user) => {
    if (!user) {
        closeDialog(dialog);
        auth.redirectToLogin('required');
    }
});

// Every accessible endpoint needs an end user's login (SecurityConfig).
if (auth.isLoggedIn()) {
    loadTypes();
    loadHubs();
} else {
    auth.redirectToLogin('required');
}
