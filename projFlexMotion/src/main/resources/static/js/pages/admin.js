import { api } from '../core/api.js';
import { toast } from '../core/ui.js';
import { actionButton, badge, cell, createLoader, element, renderTable, row, submitWith }
    from '../core/workspace.js';

const ADMIN = 'ADMIN';
const ACCOUNT_COLUMNS = ['Name', 'Email', 'Role', ''];
const HUB_COLUMNS = ['Hub', 'Technicians', 'Add a technician'];
const OPERATOR = 'OPERATOR';
/** US-02: the roles the admin can give; END_USER takes a staff role back. */
const ASSIGNABLE_ROLES = ['END_USER', 'OPERATOR', 'CLIENT_MANAGER'];
const ROLE_NAMES = {
    END_USER: 'Rider',
    OPERATOR: 'Operator',
    CLIENT_MANAGER: 'Client manager',
    ADMIN: 'Admin',
};

const MESSAGES = {
    loadFailed: 'We could not load the accounts.',
    forbidden: 'This page is for the platform admin. Your account cannot see it.',
    saveFailed: 'We could not change the role.',
    noAccounts: 'No accounts yet.',
    noMatch: 'No account matches your search.',
    accountsCaption: 'Accounts by name, with their roles',
    roleLabel: (name) => `Role of ${name}`,
    save: 'Save',
    saveLabel: (name) => `Save the role of ${name}`,
    roleSaved: (name, role) => `${name} is now ${role.toLowerCase()}.`,
    adminFixed: 'Fixed',
    noHubs: 'No accessible hubs are registered yet.',
    hubsCaption: 'Accessible hubs by name, with their technicians',
    noTechnicians: 'No technician yet',
    chooseOperator: 'Choose an operator',
    noOperators: 'No other operator',
    operatorLabel: (hub) => `Operator to add to ${hub}`,
    assign: 'Add',
    assignLabel: (hub) => `Add the operator to ${hub}`,
    assigned: (name, hub) => `${name} is now a technician of ${hub}.`,
    remove: 'Remove',
    removeLabel: (name, hub) => `Remove ${name} from ${hub}`,
    removed: (name, hub) => `${name} is no longer a technician of ${hub}.`,
};

const content = document.querySelector('[data-content]');
const accountsBox = document.querySelector('[data-accounts]');
const search = document.querySelector('[data-account-search]');
const hubsBox = document.querySelector('[data-hubs]');

let accounts = [];

/* ---------- Accounts and roles (US-02) ---------- */

function roleCell(account) {
    if (account.role === ADMIN) {
        return cell(badge(ROLE_NAMES.ADMIN, 'ink'));
    }
    const select = element('select', undefined, 'field__input');
    select.setAttribute('aria-label', MESSAGES.roleLabel(account.name));
    select.append(...ASSIGNABLE_ROLES.map((role) => new Option(ROLE_NAMES[role], role, false,
            role === account.role)));
    return cell(select);
}

function actionCell(account, roleBox) {
    if (account.role === ADMIN) {
        return cell(element('span', MESSAGES.adminFixed, 'workspace-muted'));
    }
    return cell(actionButton(MESSAGES.save, MESSAGES.saveLabel(account.name), (button) => {
        const role = roleBox.querySelector('select').value;
        submitWith(button, null,
                () => api.put(`/admin/users/${account.id}/role`, { role }),
                async (saved) => {
                    account.role = saved.role;
                    toast(MESSAGES.roleSaved(saved.name, ROLE_NAMES[saved.role]),
                            { tone: 'success' });
                    // Who can be a technician depends on the roles.
                    await loadHubs();
                },
                MESSAGES.saveFailed)
            .then((message) => message && toast(message, { tone: 'error' }));
    }, 'primary'));
}

function accountRow(account) {
    const roleBox = roleCell(account);
    return row(
        cell(account.name),
        cell(element('span', account.email, 'mono')),
        roleBox,
        actionCell(account, roleBox));
}

function matches(account, text) {
    return `${account.name} ${account.email}`.toLowerCase().includes(text);
}

function renderAccounts() {
    const text = search.value.trim().toLowerCase();
    const shown = text ? accounts.filter((account) => matches(account, text)) : accounts;
    renderTable(accountsBox, shown, {
        empty: accounts.length ? MESSAGES.noMatch : MESSAGES.noAccounts,
        caption: MESSAGES.accountsCaption,
        columns: ACCOUNT_COLUMNS,
        toRow: accountRow,
    });
}

async function loadAccounts() {
    accountsBox.setAttribute('aria-busy', 'true');
    accounts = await api.get('/admin/users');
    renderAccounts();
}

/* ---------- Hub technicians (US-17) ---------- */

let hubs = [];

/** Runs a hub change; the hub's new technicians come back and replace the old ones. */
function changeHub(button, request, success) {
    submitWith(button, null, request, (changed) => {
        hubs = hubs.map((hub) => (hub.stationId === changed.stationId ? changed : hub));
        renderHubs();
        toast(success, { tone: 'success' });
    }, MESSAGES.saveFailed).then((message) => message && toast(message, { tone: 'error' }));
}

function technicianPath(hub, user) {
    return `/admin/stations/${hub.stationId}/technicians/${user.id}`;
}

function techniciansCell(hub) {
    if (!hub.technicians.length) {
        return cell(element('span', MESSAGES.noTechnicians, 'workspace-muted'));
    }
    const list = element('ul', undefined, 'workspace-people');
    list.append(...hub.technicians.map((technician) => {
        const item = element('li', undefined, 'workspace-person');
        item.append(element('span', technician.name), actionButton(MESSAGES.remove,
                MESSAGES.removeLabel(technician.name, hub.stationName),
                (button) => changeHub(button,
                        () => api.delete(technicianPath(hub, technician)),
                        MESSAGES.removed(technician.name, hub.stationName))));
        return item;
    }));
    return cell(list);
}

/** The operators who are not technicians of the hub yet. */
function addCell(hub) {
    const staffed = new Set(hub.technicians.map((technician) => technician.id));
    const candidates = accounts.filter((account) => account.role === OPERATOR
            && !staffed.has(account.id));
    const select = element('select', undefined, 'field__input');
    select.setAttribute('aria-label', MESSAGES.operatorLabel(hub.stationName));
    const placeholder = new Option(candidates.length ? MESSAGES.chooseOperator
        : MESSAGES.noOperators, '', true, true);
    placeholder.disabled = true;
    select.append(placeholder, ...candidates.map((operator) => new Option(operator.name,
            String(operator.id))));
    const add = actionButton(MESSAGES.assign, MESSAGES.assignLabel(hub.stationName),
            (button) => {
                const operator = candidates.find((account) => String(account.id)
                        === select.value);
                if (!operator) {
                    select.focus();
                    return;
                }
                changeHub(button, () => api.put(technicianPath(hub, operator)),
                        MESSAGES.assigned(operator.name, hub.stationName));
            });
    add.disabled = !candidates.length;
    const wrapper = element('div', undefined, 'data-table__inline');
    wrapper.append(select, add);
    return cell(wrapper);
}

function renderHubs() {
    renderTable(hubsBox, hubs, {
        empty: MESSAGES.noHubs,
        caption: MESSAGES.hubsCaption,
        columns: HUB_COLUMNS,
        toRow: (hub) => row(cell(hub.stationName), techniciansCell(hub), addCell(hub)),
    });
}

async function loadHubs() {
    hubsBox.setAttribute('aria-busy', 'true');
    hubs = await api.get('/admin/hubs');
    renderHubs();
}

const load = createLoader({
    content,
    load: () => loadAccounts().then(loadHubs),
    forbidden: MESSAGES.forbidden,
    failed: MESSAGES.loadFailed,
});

search.addEventListener('input', renderAccounts);

load();