import { api } from '../core/api.js';
import { toast } from '../core/ui.js';
import { actionButton, cell, createLoader, element, formatDate, renderTable, row, showError,
    submitWith } from '../core/workspace.js';
import { checkRequired, clearErrorsOnInput } from '../core/forms.js';

const EMPTY_VALUE = '—';
/** The indicators open on the last 30 days, today included. */
const DEFAULT_PERIOD_DAYS = 30;
const STATION_COLUMNS = ['Station', 'Service', 'Docks', 'Vehicle types allowed', ''];
const NEED_COLUMNS = ['Support need', 'Vehicle types', ''];
const STATION_TYPES = { CONVENTIONAL: 'Conventional', ACCESSIBLE: 'Accessible hub' };
/** BR19: the vehicle types of each service, in the order they are offered. */
const SERVICE_TYPES = {
    CONVENTIONAL: ['E_BIKE', 'CARGO_E_BIKE'],
    ACCESSIBLE: ['WHEELCHAIR_BIKE', 'HANDBIKE', 'ADAPTED_TRICYCLE'],
};
const VEHICLE_TYPES = {
    E_BIKE: 'E-bike',
    CARGO_E_BIKE: 'Cargo e-bike',
    WHEELCHAIR_BIKE: 'Wheelchair bike',
    HANDBIKE: 'Handbike',
    ADAPTED_TRICYCLE: 'Adapted tricycle',
};

const MESSAGES = {
    loadFailed: 'We could not load the back office.',
    forbidden: 'This page is for the client manager. Your account cannot see it.',
    saveFailed: 'We could not save the change.',
    periodFailed: 'We could not load the indicators for that period.',
    periodOrder: 'The start of the period must not be after its end.',
    noStations: 'No stations are registered yet.',
    stationsCaption: 'Stations by name, with their docks and allowed vehicle types',
    tripRequired: 'Enter the maximum trip duration.',
    tripSaved: (minutes) => `Trips started from now on can last up to ${minutes} minutes.`,
    tripSince: (date) => `From 15 to 240 minutes. Set on ${date}.`,
    tripConfigured: 'From 15 to 240 minutes. The configured value applies.',
    docksLabel: (name) => `Docks at ${name}`,
    typesLabel: (name) => `Vehicle types allowed at ${name}`,
    save: 'Save',
    saveLabel: (name) => `Save the rules of ${name}`,
    noTypeChosen: 'Choose at least one vehicle type.',
    stationSaved: (name) => `Rules of ${name} saved.`,
    noNeeds: 'No support needs are defined yet.',
    needsCaption: 'Support needs by name, with the vehicle types they give access to',
    needTypesLabel: (name) => `Vehicle types for ${name}`,
    saveNeedLabel: (name) => `Save the vehicle types for ${name}`,
    needSaved: (name) => `Vehicle types for ${name} saved.`,
    needAdded: (name) => `Support need ${name} added.`,
    needNameRequired: 'Enter the name of the support need.',
    met: 'Target met',
    missed: 'Target missed',
};

const BUSINESS_TILES = [
    ['Utilisation', (b) => percent(b.utilisationPercent)],
    ['Availability', (b) => percent(b.availabilityPercent),
        (b) => target(b.availabilityTargetMet, `target ${percent(b.availabilityTargetPercent)}`)],
    ['Uses per vehicle per day', (b) => number(b.usesPerDay)],
    ['Mean time to repair', (b) => hours(b.meanTimeToRepairHours),
        (b) => target(b.repairSlaMet, `SLA ${hours(b.repairSlaHours)}`)],
];
const TECHNICAL_TILES = [
    ['API requests', (t) => number(t.requests)],
    ['Mean latency', (t) => unit(t.meanLatencyMillis, 'ms')],
    ['Error rate', (t) => percent(t.errorRatePercent)],
    ['Telemetry readings', (t) => number(t.telemetryReadings)],
    ['Mean telemetry lag', (t) => unit(t.meanTelemetryLagSeconds, 's')],
    ['Longest telemetry lag', (t) => unit(t.maxTelemetryLagSeconds, 's')],
];

const content = document.querySelector('[data-content]');
const periodForm = document.querySelector('[data-period-form]');
const periodError = document.querySelector('[data-period-error]');
const periodSubmit = document.querySelector('[data-period-submit]');
const businessBox = document.querySelector('[data-business]');
const technicalBox = document.querySelector('[data-technical]');
const rulesNotice = document.querySelector('[data-rules-notice]');
const tripForm = document.querySelector('[data-trip-form]');
const tripSince = document.querySelector('[data-trip-since]');
const tripError = document.querySelector('[data-trip-error]');
const tripSubmit = document.querySelector('[data-trip-submit]');
const stationsBox = document.querySelector('[data-station-rules]');
const needsBox = document.querySelector('[data-needs]');
const needForm = document.querySelector('[data-need-form]');
const needError = document.querySelector('[data-need-error]');
const needSubmit = document.querySelector('[data-need-submit]');

/* ---------- Indicators (US-24) ---------- */

function number(value) {
    return value === null || value === undefined ? EMPTY_VALUE
        : Number(value).toLocaleString('en-GB');
}

function unit(value, suffix) {
    return value === null || value === undefined ? EMPTY_VALUE : `${number(value)} ${suffix}`;
}

function percent(value) {
    return value === null || value === undefined ? EMPTY_VALUE : `${number(value)}%`;
}

function hours(value) {
    return unit(value, 'h');
}

/** A target with no data in the period (null) shows only what it is. */
function target(met, text) {
    if (met === null || met === undefined) {
        return text;
    }
    return `${met ? MESSAGES.met : MESSAGES.missed} (${text})`;
}

function tile(label, value, note, warning) {
    const item = element('li', undefined,
            warning ? 'workspace-tile workspace-tile--warning' : 'workspace-tile');
    item.append(element('span', value, 'workspace-tile__value'),
            element('span', label, 'workspace-tile__label'));
    if (note) {
        item.append(element('span', note, 'workspace-tile__note'));
    }
    return item;
}

function renderTiles(box, tiles, values) {
    box.replaceChildren(...tiles.map(([label, value, note]) => {
        const text = note?.(values);
        const missed = text?.startsWith(MESSAGES.missed);
        return tile(label, value(values), text, missed);
    }));
    box.setAttribute('aria-busy', 'false');
}

/** The date as the date input expects it (yyyy-mm-dd), in the browser's own time zone. */
function isoDate(date) {
    const pad = (value) => String(value).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

async function loadIndicators() {
    const { from, to } = periodForm.elements;
    const params = new URLSearchParams({ from: from.value, to: to.value });
    const indicators = await api.get(`/client/indicators?${params}`);
    renderTiles(businessBox, BUSINESS_TILES, indicators.business);
    renderTiles(technicalBox, TECHNICAL_TILES, indicators.technical);
}

function showPeriod(event) {
    event.preventDefault();
    periodError.hidden = true;
    const { from, to } = periodForm.elements;
    if (!from.value || !to.value || from.value > to.value) {
        showError(periodError, MESSAGES.periodOrder);
        return;
    }
    submitWith(periodSubmit, periodError, loadIndicators, () => {}, MESSAGES.periodFailed);
}

/* ---------- Longest trip (US-23) ---------- */

function renderRules(rules) {
    rulesNotice.textContent = `${rules.notice}.`;
    tripForm.elements.maxTripMinutes.value = rules.maxTripMinutes;
    tripSince.textContent = rules.validFrom ? MESSAGES.tripSince(formatDate(rules.validFrom))
        : MESSAGES.tripConfigured;
}

function saveTrip(event) {
    event.preventDefault();
    tripError.hidden = true;
    const invalid = checkRequired(tripForm, { maxTripMinutes: MESSAGES.tripRequired });
    if (invalid.length) {
        invalid[0].focus();
        return;
    }
    submitWith(tripSubmit, tripError,
            () => api.put('/client/rules-of-use',
                    { maxTripMinutes: Number(tripForm.elements.maxTripMinutes.value) }),
            (rules) => {
                renderRules(rules);
                toast(MESSAGES.tripSaved(rules.maxTripMinutes), { tone: 'success' });
            },
            MESSAGES.saveFailed);
}

/* ---------- Station rules (US-23) ---------- */

/** Checkboxes of the types, the chosen ones ticked, in a fieldset named by legend. */
function typeChoices(legend, types, chosen) {
    const group = element('fieldset', undefined, 'workspace-fieldset workspace-fieldset--inline');
    group.append(element('legend', legend, 'sr-only'), ...types.map((type) => {
        const label = element('label', undefined, 'workspace-check');
        const box = element('input');
        box.type = 'checkbox';
        box.value = type;
        box.checked = chosen.includes(type);
        label.append(box, VEHICLE_TYPES[type] ?? type);
        return label;
    }));
    return group;
}

function checkedTypes(group) {
    return [...group.querySelectorAll('input:checked')].map((box) => box.value);
}

/** Saves from a table row; a failure shows as a toast, since the row has no room for it. */
function saveRow(button, request, success) {
    submitWith(button, null, request, (saved) => toast(success(saved), { tone: 'success' }),
            MESSAGES.saveFailed)
        .then((message) => message && toast(message, { tone: 'error' }));
}

function stationRow(station) {
    const docks = element('input', undefined, 'field__input workspace-number');
    docks.type = 'number';
    docks.min = '1';
    docks.step = '1';
    docks.value = station.dockCapacity;
    docks.setAttribute('aria-label', MESSAGES.docksLabel(station.name));
    const types = typeChoices(MESSAGES.typesLabel(station.name),
            SERVICE_TYPES[station.type] ?? [], station.allowedTypes);
    const save = actionButton(MESSAGES.save, MESSAGES.saveLabel(station.name), (button) => {
        const allowedTypes = checkedTypes(types);
        if (!allowedTypes.length) {
            toast(MESSAGES.noTypeChosen, { tone: 'error' });
            return;
        }
        saveRow(button, () => api.put(`/client/stations/${station.id}/rules`,
                { dockCapacity: Number(docks.value), allowedTypes }),
                (saved) => MESSAGES.stationSaved(saved.name));
    }, 'primary');
    return row(
        cell(station.name),
        cell(STATION_TYPES[station.type] ?? station.type),
        cell(docks),
        cell(types),
        cell(save));
}

async function loadStations() {
    stationsBox.setAttribute('aria-busy', 'true');
    renderTable(stationsBox, await api.get('/client/stations'), {
        empty: MESSAGES.noStations,
        caption: MESSAGES.stationsCaption,
        columns: STATION_COLUMNS,
        toRow: stationRow,
    });
}

/* ---------- Support needs (US-17) ---------- */

function needRow(need) {
    const types = typeChoices(MESSAGES.needTypesLabel(need.name), SERVICE_TYPES.ACCESSIBLE,
            need.eligibleTypes);
    const save = actionButton(MESSAGES.save, MESSAGES.saveNeedLabel(need.name), (button) => {
        const eligibleTypes = checkedTypes(types);
        if (!eligibleTypes.length) {
            toast(MESSAGES.noTypeChosen, { tone: 'error' });
            return;
        }
        saveRow(button, () => api.put(`/client/support-needs/${need.id}`, { eligibleTypes }),
                (saved) => MESSAGES.needSaved(saved.name));
    }, 'primary');
    return row(cell(need.name), cell(types), cell(save));
}

async function loadNeeds() {
    needsBox.setAttribute('aria-busy', 'true');
    renderTable(needsBox, await api.get('/client/support-needs'), {
        empty: MESSAGES.noNeeds,
        caption: MESSAGES.needsCaption,
        columns: NEED_COLUMNS,
        toRow: needRow,
    });
}

function addNeed(event) {
    event.preventDefault();
    needError.hidden = true;
    const invalid = checkRequired(needForm, { name: MESSAGES.needNameRequired });
    if (invalid.length) {
        invalid[0].focus();
        return;
    }
    const eligibleTypes = checkedTypes(needForm);
    if (!eligibleTypes.length) {
        showError(needError, MESSAGES.noTypeChosen);
        return;
    }
    submitWith(needSubmit, needError,
            () => api.post('/client/support-needs',
                    { name: needForm.elements.name.value.trim(), eligibleTypes }),
            async (need) => {
                needForm.reset();
                toast(MESSAGES.needAdded(need.name), { tone: 'success' });
                await loadNeeds();
            },
            MESSAGES.saveFailed);
}

async function loadAll() {
    const [rules] = await Promise.all([
        api.get('/client/rules-of-use'),
        loadIndicators(),
        loadStations(),
        loadNeeds(),
    ]);
    renderRules(rules);
}

const load = createLoader({
    content,
    load: loadAll,
    forbidden: MESSAGES.forbidden,
    failed: MESSAGES.loadFailed,
});

const today = new Date();
const start = new Date(today);
start.setDate(today.getDate() - (DEFAULT_PERIOD_DAYS - 1));
periodForm.elements.from.value = isoDate(start);
periodForm.elements.to.value = isoDate(today);
periodForm.addEventListener('submit', showPeriod);
clearErrorsOnInput(tripForm);
tripForm.addEventListener('submit', saveTrip);
clearErrorsOnInput(needForm);
needForm.addEventListener('submit', addNeed);

load();