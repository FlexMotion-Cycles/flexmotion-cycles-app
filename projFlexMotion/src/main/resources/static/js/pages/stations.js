import { ApiError, api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { initDialog, openDialog } from '../core/dialog.js';
import {
    DURATION,
    budgetedStagger,
    enterPage,
    flipLayout,
    gsap,
    isMotionEnabled,
    pop,
    shake,
} from '../core/motion.js';
import { setBusy } from '../core/ui.js';

const ALL_TYPES = 'ALL';
const TYPES = {
    E_BIKE: { one: 'e-bike', many: 'e-bikes', label: 'E-bike' },
    CARGO_E_BIKE: { one: 'cargo e-bike', many: 'cargo e-bikes', label: 'Cargo e-bike' },
};
const ANY_TYPE = TYPES.E_BIKE;

/**
 * Colour bands of the battery meter. Display only: the API already leaves out the e-bikes
 * below the unlock minimum (BR4).
 */
const BATTERY_MEDIUM_BELOW = 60;
const BATTERY_LOW_BELOW = 35;

/** Map drawing, in SVG units of the viewBox (0 0 400 300 in stations.html). */
const MAP_WIDTH = 400;
const MAP_HEIGHT = 300;
const MAP_PADDING = 40;
const MARKER_RADIUS = 14;
/** Degrees added around the stations, so a single station still has an area to fit in. */
const MAP_MARGIN_DEGREES = 0.002;
const SVG_NS = 'http://www.w3.org/2000/svg';

const clockTime = new Intl.DateTimeFormat('en-GB', { timeStyle: 'short' });

const MESSAGES = {
    loadFailed: 'We could not load the stations.',
    empty: 'There are no stations to show right now.',
};

/** What a rider can do with an e-bike: the dialog texts and the request each one sends. */
const ACTIONS = {
    unlock: {
        label: 'Unlock',
        loggedOutLabel: 'Log in to unlock',
        path: '/trips',
        text: 'Your trip starts when the lock opens. You pay an unlock fee and a rate per minute '
                + 'until you lock the e-bike at an official dock.',
        failed: 'We could not unlock this e-bike. Please try again.',
        success: (trip) => (trip.status === 'ACTIVE'
            ? `Your trip on ${trip.vehicleCode} has started. Lock it at an official dock to end it.`
            : `Unlock sent to ${trip.vehicleCode}. Your trip starts when the lock opens.`),
    },
    reserve: {
        label: 'Reserve',
        loggedOutLabel: 'Log in to reserve',
        path: '/reservations',
        text: 'The e-bike is held only for you for 15 minutes. You pay a fixed reservation fee, '
                + 'even if you do not use it.',
        failed: 'We could not reserve this e-bike. Please try again.',
        success: (reservation) => `${reservation.vehicleCode} is yours until `
                + `${clockTime.format(new Date(reservation.expiresAt))}. Unlock it from My `
                + 'dashboard when you get there.',
    },
};

const list = document.querySelector('[data-list]');
const summary = document.querySelector('[data-summary]');
const chips = document.querySelectorAll('[data-filter]');
const refreshButton = document.querySelector('[data-refresh]');
const loadError = document.querySelector('[data-load-error]');
const mapCard = document.querySelector('[data-map-card]');
const markerLayer = document.querySelector('[data-map-markers]');
const templates = {
    station: document.querySelector('[data-station-template]'),
    ebike: document.querySelector('[data-ebike-template]'),
};
const dialog = document.querySelector('[data-ebike-dialog]');
const dialogParts = {
    station: dialog.querySelector('[data-dialog-station]'),
    action: dialog.querySelector('[data-dialog-action]'),
    code: dialog.querySelector('[data-dialog-code]'),
    details: dialog.querySelector('[data-dialog-details]'),
    text: dialog.querySelector('[data-dialog-text]'),
    error: dialog.querySelector('[data-dialog-error]'),
    success: dialog.querySelector('[data-dialog-success]'),
    successText: dialog.querySelector('[data-dialog-success-text]'),
    check: dialog.querySelector('[data-dialog-check]'),
    cancel: dialog.querySelector('[data-dialog-cancel]'),
    confirm: dialog.querySelector('[data-dialog-confirm]'),
    dashboard: dialog.querySelector('[data-dialog-dashboard]'),
};

const state = { stations: [], type: ALL_TYPES, choice: null, loaded: false };

/* ---------- Small helpers ---------- */

function quantity(value, one, many) {
    return `${value} ${value === 1 ? one : many}`;
}

function typeInfo(type) {
    return TYPES[type] ?? { one: type, many: type, label: type };
}

function matchesFilter(ebike) {
    return state.type === ALL_TYPES || ebike.type === state.type;
}

function visibleEbikes(station) {
    return station.availableEbikes.filter(matchesFilter);
}

function setField(root, field, text) {
    root.querySelector(`[data-field="${field}"]`).textContent = text;
}

function showAlert(alert, message) {
    alert.textContent = message;
    alert.hidden = false;
}

function svgElement(name, attributes = {}) {
    const element = document.createElementNS(SVG_NS, name);
    Object.entries(attributes).forEach(([key, value]) => element.setAttribute(key, value));
    return element;
}

/* ---------- List ---------- */

function batteryBand(level) {
    if (level < BATTERY_LOW_BELOW) {
        return 'battery--low';
    }
    return level < BATTERY_MEDIUM_BELOW ? 'battery--medium' : null;
}

function createEbikeRow(ebike) {
    const row = templates.ebike.content.firstElementChild.cloneNode(true);
    row.dataset.code = ebike.code;
    row.dataset.type = ebike.type;
    setField(row, 'code', ebike.code);
    setField(row, 'type', typeInfo(ebike.type).label);
    setField(row, 'battery', `${ebike.batteryLevel}%`);
    row.querySelectorAll('[data-action]').forEach((button) => {
        const { label } = ACTIONS[button.dataset.action];
        button.setAttribute('aria-label', `${label} ${ebike.code}`);
    });
    const battery = row.querySelector('[data-battery]');
    battery.style.setProperty('--level', ebike.batteryLevel);
    const band = batteryBand(ebike.batteryLevel);
    if (band) {
        battery.classList.add(band);
    }
    return row;
}

function createStationCard(station) {
    const card = templates.station.content.firstElementChild.cloneNode(true);
    card.id = `station-${station.id}`;
    card.dataset.stationId = station.id;
    // Flip matches the old and the new card by this id when the list is redrawn.
    card.dataset.flipId = card.id;
    setField(card, 'name', station.name);
    setField(card, 'docks', quantity(station.freeDocks, 'free dock', 'free docks'));
    card.querySelector('[data-ebikes]').append(...station.availableEbikes.map(createEbikeRow));
    return card;
}

/** Shows the cards and rows that match the filter, then updates counts, map and summary. */
function applyFilter() {
    const info = state.type === ALL_TYPES ? ANY_TYPE : typeInfo(state.type);
    let stationCount = 0;
    let ebikeCount = 0;
    state.stations.forEach((station) => {
        const card = document.getElementById(`station-${station.id}`);
        const shown = visibleEbikes(station).length;
        card.querySelectorAll('[data-ebike]').forEach((row) => {
            row.hidden = !matchesFilter(row.dataset);
        });
        card.hidden = state.type !== ALL_TYPES && shown === 0;
        card.querySelector('[data-field="none"]').hidden = shown > 0;
        setField(card, 'count', shown ? quantity(shown, info.one, info.many) : 'No e-bikes');
        if (!card.hidden) {
            stationCount += 1;
            ebikeCount += shown;
        }
    });
    updateMarkers();
    const stationsText = quantity(stationCount, 'station', 'stations');
    const ebikesText = quantity(ebikeCount, info.one, info.many);
    summary.textContent = state.stations.length
        ? `${stationsText} · ${ebikesText}`
        : MESSAGES.empty;
}

/** First load: cards rise in with the page entrance and the battery meters fill up. */
function enterCards() {
    const cards = list.querySelectorAll('[data-station]');
    cards.forEach((card) => {
        card.dataset.animate = 'enter';
    });
    enterPage(list);
    if (isMotionEnabled()) {
        // Animate the transform itself (cheaper than the --level variable), then hand it back
        // to the CSS rule.
        const fills = list.querySelectorAll('.battery__fill');
        gsap.from(fills, {
            scaleX: 0,
            duration: DURATION.slow * 2,
            delay: DURATION.standard,
            stagger: budgetedStagger(fills.length),
            clearProps: 'transform',
        });
    }
}

function renderStations({ flip }) {
    const build = () => {
        if (!state.stations.length) {
            const empty = document.createElement('p');
            empty.className = 'stations-empty';
            empty.textContent = MESSAGES.empty;
            list.replaceChildren(empty);
        } else {
            list.replaceChildren(...state.stations.map(createStationCard));
        }
        applyFilter();
    };
    const previous = list.querySelectorAll('[data-station]');
    if (flip && previous.length) {
        flipLayout(previous, build, { targets: '[data-station]', absolute: false });
    } else {
        build();
        enterCards();
    }
    drawMarkers({ animate: !flip });
}

async function loadStations({ flip = false } = {}) {
    setBusy(refreshButton, true);
    loadError.hidden = true;
    list.setAttribute('aria-busy', 'true');
    try {
        state.stations = await api.get('/stations');
        renderStations({ flip: flip && state.loaded });
        state.loaded = true;
    } catch (error) {
        loadError.querySelector('[data-load-error-text]').textContent =
                error instanceof ApiError ? error.message : MESSAGES.loadFailed;
        loadError.hidden = false;
        if (!state.loaded) {
            list.replaceChildren();
            summary.textContent = MESSAGES.loadFailed;
        }
    } finally {
        list.setAttribute('aria-busy', 'false');
        setBusy(refreshButton, false);
    }
}

/* ---------- Map ---------- */

/** Turns latitude/longitude into map coordinates (north up) with gsap.utils.mapRange. */
function projection(stations) {
    const latitudes = stations.map((station) => station.latitude);
    const longitudes = stations.map((station) => station.longitude);
    const west = Math.min(...longitudes) - MAP_MARGIN_DEGREES;
    const east = Math.max(...longitudes) + MAP_MARGIN_DEGREES;
    const north = Math.max(...latitudes) + MAP_MARGIN_DEGREES;
    const south = Math.min(...latitudes) - MAP_MARGIN_DEGREES;
    const toX = gsap.utils.mapRange(west, east, MAP_PADDING, MAP_WIDTH - MAP_PADDING);
    const toY = gsap.utils.mapRange(north, south, MAP_PADDING, MAP_HEIGHT - MAP_PADDING);
    return (station) => ({ x: toX(station.longitude), y: toY(station.latitude) });
}

function drawMarkers({ animate }) {
    // Without GSAP there is no projection: the list alone still has everything.
    mapCard.hidden = !gsap;
    if (!gsap) {
        return;
    }
    const position = projection(state.stations);
    const markers = state.stations.map((station) => {
        const { x, y } = position(station);
        const marker = svgElement('g', {
            class: 'stations-map__marker',
            transform: `translate(${x} ${y})`,
            'data-station-id': station.id,
        });
        const title = svgElement('title');
        title.textContent = station.name;
        const body = svgElement('g');
        body.append(svgElement('circle', { class: 'stations-map__dot', r: MARKER_RADIUS }),
                svgElement('text', {
                    class: 'stations-map__count',
                    'text-anchor': 'middle',
                    'dominant-baseline': 'central',
                }));
        marker.append(title, body);
        return marker;
    });
    markerLayer.replaceChildren(...markers);
    updateMarkers();
    if (animate && isMotionEnabled()) {
        gsap.from(markers.map((marker) => marker.lastChild), {
            scale: 0,
            transformOrigin: '50% 50%',
            ease: 'back.out(1.7)',
            duration: DURATION.slow,
            delay: DURATION.standard,
            stagger: budgetedStagger(markers.length),
        });
    }
}

function updateMarkers() {
    state.stations.forEach((station) => {
        const marker = markerLayer.querySelector(`[data-station-id="${station.id}"]`);
        if (!marker) {
            return;
        }
        const shown = visibleEbikes(station).length;
        marker.querySelector('text').textContent = String(shown);
        marker.classList.toggle('is-empty', shown === 0);
    });
}

function setActiveMarker(stationId) {
    markerLayer.querySelectorAll('[data-station-id]').forEach((marker) => {
        marker.classList.toggle('is-active', marker.dataset.stationId === stationId);
    });
}

/** Clicking a station on the map brings its card into view and rings it briefly. */
function showStationCard(event) {
    const marker = event.target.closest('[data-station-id]');
    const card = marker && document.getElementById(`station-${marker.dataset.stationId}`);
    if (!card || card.hidden) {
        return;
    }
    card.scrollIntoView({ behavior: isMotionEnabled() ? 'smooth' : 'auto', block: 'center' });
    card.classList.add('is-highlighted');
    card.addEventListener('animationend', () => card.classList.remove('is-highlighted'),
            { once: true });
}

/* ---------- Unlock or reserve dialog ---------- */

function openAction(button) {
    const code = button.closest('[data-ebike]').dataset.code;
    const station = state.stations
            .find((candidate) => candidate.availableEbikes.some((ebike) => ebike.code === code));
    const ebike = station?.availableEbikes.find((candidate) => candidate.code === code);
    if (!ebike) {
        return;
    }
    const action = ACTIONS[button.dataset.action];
    state.choice = { action, ebike };
    dialogParts.station.textContent = station.name;
    dialogParts.action.textContent = action.label;
    dialogParts.code.textContent = ebike.code;
    dialogParts.text.textContent = action.text;
    dialogParts.details.textContent =
            `${typeInfo(ebike.type).label} · battery ${ebike.batteryLevel}%`;
    dialogParts.error.hidden = true;
    dialogParts.success.hidden = true;
    dialogParts.confirm.hidden = false;
    dialogParts.confirm.textContent = auth.isLoggedIn() ? action.label : action.loggedOutLabel;
    dialogParts.dashboard.hidden = true;
    dialogParts.cancel.textContent = 'Cancel';
    openDialog(dialog);
}

function showSuccess(message) {
    dialogParts.successText.textContent = message;
    dialogParts.success.hidden = false;
    pop(dialogParts.check);
    dialogParts.confirm.hidden = true;
    dialogParts.dashboard.hidden = false;
    dialogParts.cancel.textContent = 'Done';
    dialogParts.cancel.focus();
}

async function confirmAction() {
    if (!auth.isLoggedIn()) {
        auth.redirectToLogin('required');
        return;
    }
    const { action, ebike } = state.choice;
    dialogParts.error.hidden = true;
    setBusy(dialogParts.confirm, true);
    try {
        showSuccess(action.success(await api.post(action.path, { vehicleCode: ebike.code })));
        loadStations({ flip: true });
    } catch (error) {
        if (!(error instanceof ApiError)) {
            showAlert(dialogParts.error, action.failed);
            return;
        }
        if (error.isUnauthorized) {
            auth.redirectToLogin('expired');
            return;
        }
        // 409 (already riding or reserving, e-bike taken, no card) and 404 explain themselves.
        showAlert(dialogParts.error, error.message);
        shake(dialogParts.error);
        if (error.isConflict || error.isNotFound) {
            loadStations({ flip: true });
        }
    } finally {
        setBusy(dialogParts.confirm, false);
    }
}

/* ---------- Events ---------- */

chips.forEach((chip) => chip.addEventListener('click', () => {
    if (chip.dataset.filter === state.type) {
        return;
    }
    state.type = chip.dataset.filter;
    chips.forEach((other) => other.setAttribute('aria-pressed', String(other === chip)));
    flipLayout(list.querySelectorAll('[data-station]'), applyFilter, { absolute: false });
}));

list.addEventListener('click', (event) => {
    const button = event.target.closest('[data-action]');
    if (button) {
        openAction(button);
    }
});

// The map follows the card under the pointer or the keyboard focus.
const followCard = (event) => {
    setActiveMarker(event.target.closest('[data-station]')?.dataset.stationId);
};
list.addEventListener('pointerover', followCard);
list.addEventListener('focusin', followCard);
list.addEventListener('pointerleave', () => setActiveMarker(null));
list.addEventListener('focusout', (event) => {
    if (!list.contains(event.relatedTarget)) {
        setActiveMarker(null);
    }
});
markerLayer.addEventListener('click', showStationCard);

refreshButton.addEventListener('click', () => loadStations({ flip: true }));
loadError.querySelector('[data-retry]').addEventListener('click', () => loadStations());
dialogParts.confirm.addEventListener('click', confirmAction);
initDialog(dialog);

loadStations();