import { api } from '../core/api.js';
import { closeDialog, initDialog, openDialog } from '../core/dialog.js';
import { toast } from '../core/ui.js';
import { actionButton, badge, cell, createLoader, element, renderTable, row, submitWith }
    from '../core/workspace.js';

const EMPTY_VALUE = '—';
const VEHICLE_COLUMNS = ['Vehicle', 'Type', 'State', 'Station', 'Battery', ''];
const VEHICLE_STATES = {
    AVAILABLE: 'Available',
    RESERVED: 'Reserved',
    IN_USE: 'In use',
    MAINTENANCE: 'Maintenance',
    REMOVED: 'Removed',
};
const VEHICLE_TYPES = {
    E_BIKE: 'E-bike',
    CARGO_E_BIKE: 'Cargo e-bike',
    WHEELCHAIR_BIKE: 'Wheelchair bike',
    HANDBIKE: 'Handbike',
    ADAPTED_TRICYCLE: 'Adapted tricycle',
};
/** US-04: only an AVAILABLE or MAINTENANCE vehicle can be removed. */
const REMOVABLE = ['AVAILABLE', 'MAINTENANCE'];

const MESSAGES = {
    loadFailed: 'We could not load the fleet.',
    forbidden: 'This page is for operators. Your account cannot see it.',
    actionFailed: 'We could not change the vehicle.',
    noVehicles: 'No vehicles are registered yet.',
    vehiclesCaption: 'Vehicles by code, with what can be done to each',
    noReading: 'No reading yet',
    lowBattery: 'Low battery',
    swapWaiting: 'Battery swap due',
    deactivate: 'Take out of service',
    deactivated: (code) => `${code} is out of service.`,
    activate: 'Put back in service',
    activated: (code) => `${code} is back in service.`,
    swap: 'Record battery swap',
    swapped: (code) => `Battery swap of ${code} recorded.`,
    remove: 'Remove',
    removed: (code) => `${code} removed.`,
    actionLabel: (action, code) => `${action}: ${code}`,
};

const content = document.querySelector('[data-content]');
const vehiclesBox = document.querySelector('[data-vehicles]');
const refreshButton = document.querySelector('[data-refresh]');
const removeDialog = document.querySelector('[data-remove-dialog]');
const removeForm = document.querySelector('[data-remove-form]');
const removeCode = document.querySelector('[data-remove-code]');
const removeError = document.querySelector('[data-remove-error]');
const removeConfirm = document.querySelector('[data-remove-confirm]');

let removing = null;

/** Runs a row action; a failure (e.g. 409, invalid transition) shows as a toast. */
function rowAction(button, request, success) {
    return submitWith(button, null, request, async () => {
        toast(success, { tone: 'success' });
        await load();
    }, MESSAGES.actionFailed).then((message) => message && toast(message, { tone: 'error' }));
}

function vehicleButton(text, vehicle, onClick, tone) {
    return actionButton(text, MESSAGES.actionLabel(text, vehicle.code), onClick, tone);
}

/* ---------- Vehicles (US-04, US-22) ---------- */

function batteryCell(vehicle, swapDue) {
    if (vehicle.batteryLevel === null || vehicle.batteryLevel === undefined) {
        return cell(element('span', MESSAGES.noReading, 'workspace-muted'));
    }
    const level = `${vehicle.batteryLevel}%`;
    if (swapDue) {
        return cell(level, ' ', badge(MESSAGES.swapWaiting, 'danger'));
    }
    return vehicle.lowBattery ? cell(level, ' ', badge(MESSAGES.lowBattery, 'danger'))
        : cell(level);
}

function actionsCell(vehicle, swapDue) {
    const actions = element('div', undefined, 'data-table__actions');
    const patch = (action, success) => (button) => rowAction(button,
            () => api.patch(`/vehicles/${vehicle.id}/${action}`), success);
    if (swapDue) {
        actions.append(vehicleButton(MESSAGES.swap, vehicle, (button) => rowAction(button,
                () => api.post(`/vehicles/${encodeURIComponent(vehicle.code)}/battery-swap`),
                MESSAGES.swapped(vehicle.code)), 'primary'));
    }
    if (vehicle.status === 'AVAILABLE') {
        actions.append(vehicleButton(MESSAGES.deactivate, vehicle,
                patch('deactivate', MESSAGES.deactivated(vehicle.code))));
    } else if (vehicle.status === 'MAINTENANCE' && !swapDue) {
        actions.append(vehicleButton(MESSAGES.activate, vehicle,
                patch('activate', MESSAGES.activated(vehicle.code))));
    }
    if (REMOVABLE.includes(vehicle.status)) {
        actions.append(vehicleButton(MESSAGES.remove, vehicle, () => openRemoveDialog(vehicle)));
    }
    return cell(actions);
}

function vehicleRow(vehicle, swapCodes) {
    const swapDue = swapCodes.has(vehicle.code);
    return row(
        cell(element('span', vehicle.code, 'mono')),
        cell(VEHICLE_TYPES[vehicle.type] ?? vehicle.type),
        cell(VEHICLE_STATES[vehicle.status] ?? vehicle.status),
        cell(vehicle.station ?? EMPTY_VALUE),
        batteryCell(vehicle, swapDue),
        actionsCell(vehicle, swapDue));
}

/** The operator dashboard has the whole fleet and the open battery-swap tasks (US-05). */
async function loadFleet() {
    vehiclesBox.setAttribute('aria-busy', 'true');
    const dashboard = await api.get('/operator/dashboard');
    const swapCodes = new Set(dashboard.openSwapTasks.map((task) => task.vehicleCode));
    renderTable(vehiclesBox, dashboard.vehicles, {
        empty: MESSAGES.noVehicles,
        caption: MESSAGES.vehiclesCaption,
        columns: VEHICLE_COLUMNS,
        toRow: (vehicle) => vehicleRow(vehicle, swapCodes),
    });
    return dashboard;
}

const load = createLoader({
    content,
    load: loadFleet,
    forbidden: MESSAGES.forbidden,
    failed: MESSAGES.loadFailed,
});

/* ---------- Remove (final) ---------- */

function openRemoveDialog(vehicle) {
    removing = vehicle;
    removeError.hidden = true;
    removeCode.textContent = vehicle.code;
    openDialog(removeDialog);
}

function removeVehicle(event) {
    event.preventDefault();
    submitWith(removeConfirm, removeError,
            () => api.patch(`/vehicles/${removing.id}/remove`),
            async () => {
                closeDialog(removeDialog);
                toast(MESSAGES.removed(removing.code), { tone: 'success' });
                await load();
            },
            MESSAGES.actionFailed);
}

initDialog(removeDialog);
removeForm.addEventListener('submit', removeVehicle);
refreshButton.addEventListener('click', load);

load();