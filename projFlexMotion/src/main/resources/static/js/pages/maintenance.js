import { api } from '../core/api.js';
import { auth } from '../core/auth.js';
import { closeDialog, initDialog, openDialog } from '../core/dialog.js';
import { checkRequired, clearErrorsOnInput } from '../core/forms.js';
import { toast } from '../core/ui.js';
import { actionButton, badge, cell, createLoader, element, formatDate, renderTable, row,
    submitWith } from '../core/workspace.js';

const TICKET_COLUMNS = ['Deadline', 'Vehicle', 'Origin', 'Problem', 'Technician', ''];
const TICKET_ORIGINS = { USER_REPORT: 'User report', STAFF: 'Staff', FAULT_EVENT: 'Fault event' };
const USER_REPORT = 'USER_REPORT';

const MESSAGES = {
    loadFailed: 'We could not load the maintenance tickets.',
    forbidden: 'This page is for operators. Your account cannot see it.',
    actionFailed: 'We could not update the ticket.',
    noTickets: 'There are no open maintenance tickets.',
    ticketsCaption: 'Open maintenance tickets, due first at the top',
    overdue: 'Overdue',
    noDescription: 'No description',
    unassigned: 'Choose a technician',
    technicianLabel: (code) => `Technician for the ticket of ${code}`,
    assign: 'Assign',
    assignLabel: (code) => `Assign the ticket of ${code}`,
    assigned: (code, name) => `The ticket of ${code} is assigned to ${name}.`,
    close: 'Close',
    closeLabel: (code) => `Close the ticket of ${code}`,
    closed: (code) => `Ticket of ${code} closed.`,
    confirmDamage: 'Confirm damage',
    confirmDamageLabel: (code) => `Confirm the damage on ${code}`,
    damageConfirmed: (code) => `Damage on ${code} confirmed. The previous rider is charged.`,
    opened: (code) => `Ticket opened for ${code}. The vehicle is in maintenance.`,
    vehicleRequired: 'Enter the code of the vehicle.',
    descriptionRequired: 'Say what is wrong.',
    costRequired: 'Enter the repair cost.',
};

const content = document.querySelector('[data-content]');
const ticketsBox = document.querySelector('[data-tickets]');
const refreshButton = document.querySelector('[data-refresh]');
const openForm = document.querySelector('[data-open-form]');
const openError = document.querySelector('[data-open-error]');
const openSubmit = document.querySelector('[data-open-submit]');
const damageDialog = document.querySelector('[data-damage-dialog]');
const damageForm = document.querySelector('[data-damage-form]');
const damageCode = document.querySelector('[data-damage-code]');
const damageError = document.querySelector('[data-damage-error]');
const damageConfirm = document.querySelector('[data-damage-confirm]');

let technicians = [];
let confirming = null;

/** Runs a row action; a failure shows as a toast, since the row has no room for it. */
function rowAction(button, request, success) {
    return submitWith(button, null, request, async (result) => {
        toast(success(result), { tone: 'success' });
        await load();
    }, MESSAGES.actionFailed).then((message) => message && toast(message, { tone: 'error' }));
}

/* ---------- Open tickets (US-20) ---------- */

function deadlineCell(ticket) {
    const overdue = Date.parse(ticket.deadline) < Date.now();
    return overdue
        ? cell(formatDate(ticket.deadline), ' ', badge(MESSAGES.overdue, 'danger'))
        : cell(formatDate(ticket.deadline));
}

/** Any operator can be assigned; the select keeps the current technician chosen. */
function technicianCell(ticket) {
    const select = element('select', undefined, 'field__input');
    select.setAttribute('aria-label', MESSAGES.technicianLabel(ticket.vehicleCode));
    const placeholder = new Option(MESSAGES.unassigned, '', true, !ticket.technician);
    placeholder.disabled = true;
    select.append(placeholder, ...technicians.map((technician) => new Option(
            technician.name, String(technician.id), false,
            technician.email === ticket.technician)));
    const assign = actionButton(MESSAGES.assign, MESSAGES.assignLabel(ticket.vehicleCode),
            (button) => {
                if (!select.value) {
                    select.focus();
                    return;
                }
                rowAction(button, () => api.put(`/maintenance-tickets/${ticket.id}/technician`,
                        { technicianId: Number(select.value) }),
                        () => MESSAGES.assigned(ticket.vehicleCode,
                                select.selectedOptions[0].textContent));
            });
    const wrapper = element('div', undefined, 'data-table__inline');
    wrapper.append(select, assign);
    return cell(wrapper);
}

/** Only the assigned technician closes the ticket or confirms the damage (US-20, US-21). */
function actionsCell(ticket) {
    const actions = element('div', undefined, 'data-table__actions');
    if (ticket.technician && ticket.technician === auth.currentUser()?.email) {
        if (ticket.origin === USER_REPORT && !ticket.liableUser) {
            actions.append(actionButton(MESSAGES.confirmDamage,
                    MESSAGES.confirmDamageLabel(ticket.vehicleCode),
                    () => openDamageDialog(ticket)));
        }
        actions.append(actionButton(MESSAGES.close, MESSAGES.closeLabel(ticket.vehicleCode),
                (button) => rowAction(button,
                        () => api.post(`/maintenance-tickets/${ticket.id}/close`),
                        () => MESSAGES.closed(ticket.vehicleCode)),
                'primary'));
    }
    return cell(actions);
}

function ticketRow(ticket) {
    const problem = cell(ticket.description ?? element('span', MESSAGES.noDescription,
            'workspace-muted'));
    problem.className = 'data-table__text';
    return row(
        deadlineCell(ticket),
        cell(element('span', ticket.vehicleCode, 'mono')),
        cell(TICKET_ORIGINS[ticket.origin] ?? ticket.origin),
        problem,
        technicianCell(ticket),
        actionsCell(ticket));
}

async function loadTickets() {
    ticketsBox.setAttribute('aria-busy', 'true');
    const [tickets, operators] = await Promise.all([
        api.get('/maintenance-tickets'),
        api.get('/maintenance-tickets/technicians'),
    ]);
    technicians = operators;
    renderTable(ticketsBox, tickets, {
        empty: MESSAGES.noTickets,
        caption: MESSAGES.ticketsCaption,
        columns: TICKET_COLUMNS,
        toRow: ticketRow,
    });
}

const load = createLoader({
    content,
    load: loadTickets,
    forbidden: MESSAGES.forbidden,
    failed: MESSAGES.loadFailed,
});

/* ---------- Open a ticket ---------- */

function openTicket(event) {
    event.preventDefault();
    openError.hidden = true;
    const invalid = checkRequired(openForm, {
        vehicleCode: MESSAGES.vehicleRequired,
        description: MESSAGES.descriptionRequired,
    });
    if (invalid.length) {
        invalid[0].focus();
        return;
    }
    const vehicleCode = openForm.elements.vehicleCode.value.trim();
    submitWith(openSubmit, openError,
            () => api.post('/maintenance-tickets', {
                vehicleCode,
                description: openForm.elements.description.value.trim(),
            }),
            async (ticket) => {
                openForm.reset();
                toast(MESSAGES.opened(ticket.vehicleCode), { tone: 'success' });
                await load();
            },
            MESSAGES.actionFailed);
}

/* ---------- Damage confirmation (US-21) ---------- */

function openDamageDialog(ticket) {
    confirming = ticket;
    damageForm.reset();
    damageError.hidden = true;
    damageCode.textContent = ticket.vehicleCode;
    openDialog(damageDialog);
}

function confirmDamage(event) {
    event.preventDefault();
    const invalid = checkRequired(damageForm, { repairCost: MESSAGES.costRequired });
    if (invalid.length) {
        invalid[0].focus();
        return;
    }
    submitWith(damageConfirm, damageError,
            () => api.post(`/maintenance-tickets/${confirming.id}/damage-confirmation`,
                    { repairCost: damageForm.elements.repairCost.value }),
            async () => {
                closeDialog(damageDialog);
                toast(MESSAGES.damageConfirmed(confirming.vehicleCode), { tone: 'success' });
                await load();
            },
            MESSAGES.actionFailed);
}

clearErrorsOnInput(openForm);
openForm.addEventListener('submit', openTicket);
initDialog(damageDialog);
clearErrorsOnInput(damageForm);
damageForm.addEventListener('submit', confirmDamage);
refreshButton.addEventListener('click', load);

load();