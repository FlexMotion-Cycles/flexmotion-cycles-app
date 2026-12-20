import { ApiError, api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { DURATION, budgetedStagger, countUp, enterPage, gsap, isMotionEnabled }
    from '../core/motion.js';
import { setBusy } from '../core/ui.js';

/** The page asks the API again this often while it is visible (display only). */
const REFRESH_INTERVAL_MS = 60000;
const LOCALE = 'en-GB';
const EMPTY_VALUE = '—';
const COORDINATE_DECIMALS = 5;
const MINUTE_MS = 60000;
const MINUTES_PER_HOUR = 60;
const HOURS_PER_DAY = 24;

const dateTime = new Intl.DateTimeFormat(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
const clockTime = new Intl.DateTimeFormat(LOCALE, { timeStyle: 'short' });

const VEHICLE_STATES = {
    AVAILABLE: 'Available',
    RESERVED: 'Reserved',
    IN_USE: 'In use',
    MAINTENANCE: 'Maintenance',
    REMOVED: 'Removed',
};
/** How the states that take a dock read inside a sentence ("2 available · 1 reserved"). */
const DOCKED_STATES = {
    AVAILABLE: 'available',
    RESERVED: 'reserved',
    MAINTENANCE: 'in maintenance',
};
const VEHICLE_TYPES = {
    E_BIKE: 'E-bike',
    CARGO_E_BIKE: 'Cargo e-bike',
    WHEELCHAIR_BIKE: 'Wheelchair bike',
    HANDBIKE: 'Handbike',
    ADAPTED_TRICYCLE: 'Adapted tricycle',
};
const STATION_TYPES = { CONVENTIONAL: 'Conventional', ACCESSIBLE: 'Accessible' };
const TICKET_ORIGINS = { USER_REPORT: 'User report', STAFF: 'Staff', FAULT_EVENT: 'Fault event' };
const TICKET_COLUMNS = ['Deadline', 'Vehicle', 'Origin', 'Opened', 'Technician', 'SLA'];
const SWAP_COLUMNS = ['Opened', 'Vehicle', 'State', 'Station', 'Battery'];
const VEHICLE_COLUMNS = ['Vehicle', 'Type', 'State', 'Station', 'Battery', 'Position',
    'Last reading'];

const MESSAGES = {
    loadFailed: 'We could not load the operator dashboard.',
    forbidden: 'This page is for operators. Your account cannot see it.',
    noStations: 'No stations are registered yet.',
    noTickets: 'There are no open maintenance tickets.',
    noVehicles: 'No vehicles are registered yet.',
    ticketsCaption: 'Open maintenance tickets, due first at the top',
    vehiclesCaption: 'Vehicles with their latest telemetry reading',
    lowBatteryTile: 'Low battery',
    noReading: 'No reading yet',
    unassigned: 'Unassigned',
    lowBattery: 'Low battery',
    full: 'Full',
    empty: 'Empty',
    atRisk: 'At risk',
    overdue: 'Overdue',
    onTrack: 'On track',
    noSwaps: 'No vehicle is waiting for a battery swap.',
    swapsCaption: 'Open battery-swap tasks, waiting the longest at the top',
    updated: (when) => `Updated at ${when}`,
    dueIn: (duration) => `in ${duration}`,
    overdueBy: (duration) => `${duration} overdue`,
    slaTitle: (count) => (count === 1
        ? '1 ticket without a technician is 8 hours or less from its deadline'
        : `${count} tickets without a technician are 8 hours or less from their deadline`),
};

const updated = document.querySelector('[data-updated]');
const refreshButton = document.querySelector('[data-refresh]');
const loadError = document.querySelector('[data-load-error]');
const loadErrorText = document.querySelector('[data-load-error-text]');
const retryButton = document.querySelector('[data-retry]');
const slaAlert = document.querySelector('[data-sla-alert]');
const slaAlertTitle = document.querySelector('[data-sla-alert-title]');
const slaAlertVehicles = document.querySelector('[data-sla-alert-vehicles]');
const content = document.querySelector('[data-content]');
const statesBox = document.querySelector('[data-states]');
const stationsBox = document.querySelector('[data-stations]');
const ticketsBox = document.querySelector('[data-tickets]');
const swapsBox = document.querySelector('[data-swaps]');
const vehiclesBox = document.querySelector('[data-vehicles]');
const stationTemplate = document.querySelector('[data-station-template]');

let refreshTimer = null;
let loaded = false;

/* ---------- Formatting ---------- */

function formatDate(value) {
    return value ? dateTime.format(new Date(value)) : EMPTY_VALUE;
}

/** "45 min", "8 h", "7 h 55 min" or "1 d 4 h". */
function formatDuration(milliseconds) {
    const minutes = Math.floor(Math.abs(milliseconds) / MINUTE_MS);
    const hours = Math.floor(minutes / MINUTES_PER_HOUR);
    if (hours >= HOURS_PER_DAY) {
        return `${Math.floor(hours / HOURS_PER_DAY)} d ${hours % HOURS_PER_DAY} h`;
    }
    const rest = minutes % MINUTES_PER_HOUR;
    if (!hours) {
        return `${rest} min`;
    }
    return rest ? `${hours} h ${rest} min` : `${hours} h`;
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

function badge(text, tone) {
    return element('span', text, tone ? `badge badge--${tone}` : 'badge');
}

function setField(root, field, text) {
    root.querySelector(`[data-field="${field}"]`).textContent = text;
}

/** Writes only when the text changes, so live regions do not repeat themselves. */
function setText(node, text) {
    if (node.textContent !== text) {
        node.textContent = text;
    }
}

/* ---------- SLA alert (BR24) ---------- */

function renderSlaAlert(tickets) {
    const atRisk = tickets.filter((ticket) => ticket.slaAlert);
    slaAlert.hidden = atRisk.length === 0;
    if (atRisk.length) {
        setText(slaAlertTitle, MESSAGES.slaTitle(atRisk.length));
        setText(slaAlertVehicles, atRisk.map((ticket) => ticket.vehicleCode).join(', '));
    }
}

/* ---------- Fleet by state ---------- */

function tile(label, value, className) {
    const item = element('li', undefined, ['operator-tile', className].filter(Boolean).join(' '));
    const number = element('span', String(value), 'operator-tile__value');
    number.dataset.value = String(value);
    item.append(number, element('span', label, 'operator-tile__label'));
    return item;
}

function renderStates(vehiclesByState, vehicles) {
    const lowBattery = vehicles.filter((vehicle) => vehicle.lowBattery).length;
    statesBox.replaceChildren(
        ...Object.entries(VEHICLE_STATES).map(([state, label]) =>
            tile(label, vehiclesByState[state] ?? 0)),
        tile(MESSAGES.lowBatteryTile, lowBattery,
            lowBattery ? 'operator-tile--warning' : null));
}

/* ---------- Stations ---------- */

function stationCard(station) {
    const card = stationTemplate.content.firstElementChild.cloneNode(true);
    setField(card, 'name', station.name);
    setField(card, 'type', STATION_TYPES[station.type] ?? station.type);
    setField(card, 'docked', String(station.docked));
    setField(card, 'capacity', String(station.dockCapacity));
    setField(card, 'states', Object.entries(DOCKED_STATES)
            .map(([state, label]) => `${station.dockedByState[state] ?? 0} ${label}`)
            .join(' · '));
    const full = station.docked >= station.dockCapacity;
    const empty = station.docked === 0;
    // Full (no dock to return to) or empty (nothing to rent): both call for rebalancing.
    if (full || empty) {
        const flag = card.querySelector('[data-field="flag"]');
        flag.textContent = full ? MESSAGES.full : MESSAGES.empty;
        flag.classList.add('badge--sand');
        flag.hidden = false;
        card.classList.add(full ? 'is-full' : 'is-empty');
    }
    const ratio = station.dockCapacity ? Math.min(station.docked / station.dockCapacity, 1) : 0;
    card.querySelector('[data-field="bar"]').style.setProperty('--fill', String(ratio));
    return card;
}

function renderStations(stations) {
    stationsBox.replaceChildren(...(stations.length
        ? stations.map(stationCard)
        : [element('li', MESSAGES.noStations, 'operator-empty')]));
}

/* ---------- Tables ---------- */

function table(caption, columns, rows) {
    const result = element('table', undefined, 'operator-table__table');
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

function cell(...children) {
    const td = document.createElement('td');
    td.append(...children);
    return td;
}

function renderTable(box, items, emptyText, caption, columns, toRow) {
    box.replaceChildren(items.length
        ? table(caption, columns, items.map(toRow))
        : element('p', emptyText, 'operator-empty'));
}

/** The time left is measured from the server's clock, the same one that raises the alert. */
function ticketRow(ticket, generatedAt) {
    const left = Date.parse(ticket.deadline) - Date.parse(generatedAt);
    const overdue = left < 0;
    let status = badge(MESSAGES.onTrack);
    if (ticket.slaAlert) {
        status = badge(MESSAGES.atRisk, 'danger');
    } else if (overdue) {
        status = badge(MESSAGES.overdue, 'sand');
    }
    const tr = document.createElement('tr');
    tr.classList.toggle('is-alert', ticket.slaAlert);
    tr.append(
        cell(formatDate(ticket.deadline), ' ',
            element('span', overdue ? MESSAGES.overdueBy(formatDuration(left))
                : MESSAGES.dueIn(formatDuration(left)), 'operator-muted')),
        cell(element('span', ticket.vehicleCode, 'mono')),
        cell(TICKET_ORIGINS[ticket.origin] ?? ticket.origin),
        cell(formatDate(ticket.openedAt)),
        cell(ticket.technician ?? element('span', MESSAGES.unassigned, 'operator-muted')),
        cell(status));
    return tr;
}

/** BR15: a vehicle in use has no station; its battery is swapped after the trip. */
function swapRow(task) {
    const tr = document.createElement('tr');
    tr.append(
        cell(formatDate(task.createdAt)),
        cell(element('span', task.vehicleCode, 'mono')),
        cell(VEHICLE_STATES[task.vehicleStatus] ?? task.vehicleStatus),
        cell(task.station ?? EMPTY_VALUE),
        cell(`${task.batteryLevel}%`));
    return tr;
}

/** BR15: a low battery is shown with words and colour, never colour alone. */
function batteryCell(vehicle) {
    if (vehicle.batteryLevel === null || vehicle.batteryLevel === undefined) {
        return cell(element('span', MESSAGES.noReading, 'operator-muted'));
    }
    const meter = element('span', undefined, 'battery');
    meter.style.setProperty('--level', String(vehicle.batteryLevel));
    const track = element('span', undefined, 'battery__track');
    track.setAttribute('aria-hidden', 'true');
    track.append(element('span', undefined, 'battery__fill'));
    meter.append(track, `${vehicle.batteryLevel}%`);
    if (!vehicle.lowBattery) {
        return cell(meter);
    }
    meter.classList.add('battery--low');
    return cell(meter, ' ', badge(MESSAGES.lowBattery, 'danger'));
}

function positionCell(vehicle) {
    if (vehicle.latitude === null || vehicle.latitude === undefined) {
        return cell(EMPTY_VALUE);
    }
    return cell(element('span', `${vehicle.latitude.toFixed(COORDINATE_DECIMALS)}, `
            + `${vehicle.longitude.toFixed(COORDINATE_DECIMALS)}`, 'mono'));
}

function vehicleRow(vehicle) {
    const tr = document.createElement('tr');
    tr.classList.toggle('is-low', vehicle.lowBattery);
    tr.append(
        cell(element('span', vehicle.code, 'mono')),
        cell(VEHICLE_TYPES[vehicle.type] ?? vehicle.type),
        cell(VEHICLE_STATES[vehicle.status] ?? vehicle.status),
        cell(vehicle.station ?? EMPTY_VALUE),
        batteryCell(vehicle),
        positionCell(vehicle),
        cell(formatDate(vehicle.lastTelemetryAt)));
    return tr;
}

/* ---------- Motion ---------- */

/** First load only: tiles and station cards rise in, counts go up and the bars fill. */
function enterContent() {
    const items = content.querySelectorAll('.operator-tile, .operator-station');
    items.forEach((item) => {
        item.dataset.animate = 'enter';
    });
    enterPage(content);
    statesBox.querySelectorAll('[data-value]').forEach((number) => {
        countUp(number, Number(number.dataset.value));
    });
    if (isMotionEnabled()) {
        // Animate the transform itself, then hand it back to the CSS rule (--fill).
        const fills = content.querySelectorAll('.operator-bar__fill, .battery__fill');
        gsap.from(fills, {
            scaleX: 0,
            duration: DURATION.slow * 2,
            delay: DURATION.standard,
            stagger: budgetedStagger(fills.length),
            clearProps: 'transform',
        });
    }
}

/* ---------- Loading ---------- */

function render(dashboard) {
    setText(updated, MESSAGES.updated(clockTime.format(new Date(dashboard.generatedAt))));
    renderSlaAlert(dashboard.openTickets);
    renderStates(dashboard.vehiclesByState, dashboard.vehicles);
    renderStations(dashboard.stations);
    renderTable(ticketsBox, dashboard.openTickets, MESSAGES.noTickets, MESSAGES.ticketsCaption,
            TICKET_COLUMNS, (ticket) => ticketRow(ticket, dashboard.generatedAt));
    renderTable(swapsBox, dashboard.openSwapTasks, MESSAGES.noSwaps, MESSAGES.swapsCaption,
            SWAP_COLUMNS, swapRow);
    renderTable(vehiclesBox, dashboard.vehicles, MESSAGES.noVehicles,
            MESSAGES.vehiclesCaption, VEHICLE_COLUMNS, vehicleRow);
}

function setLoading(loading) {
    [statesBox, stationsBox, ticketsBox, swapsBox, vehiclesBox].forEach((box) => {
        box.setAttribute('aria-busy', String(loading));
    });
    setBusy(refreshButton, loading);
}

function scheduleRefresh() {
    window.clearTimeout(refreshTimer);
    if (!document.hidden) {
        refreshTimer = window.setTimeout(loadDashboard, REFRESH_INTERVAL_MS);
    }
}

function showError(message, { canRetry }) {
    loadErrorText.textContent = message;
    retryButton.hidden = !canRetry;
    loadError.hidden = false;
}

async function loadDashboard() {
    if (!auth.isLoggedIn()) {
        auth.redirectToLogin('required');
        return;
    }
    window.clearTimeout(refreshTimer);
    loadError.hidden = true;
    setLoading(true);
    try {
        render(await api.get('/operator/dashboard'));
        content.hidden = false;
        if (!loaded) {
            enterContent();
            loaded = true;
        }
        scheduleRefresh();
    } catch (error) {
        if (error instanceof ApiError && error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        if (error instanceof ApiError && error.isForbidden) {
            content.hidden = true;
            slaAlert.hidden = true;
            showError(MESSAGES.forbidden, { canRetry: false });
            return;
        }
        // Keep what is on screen from the last successful load, if any.
        showError(error instanceof ApiError ? error.message : MESSAGES.loadFailed,
                { canRetry: true });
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