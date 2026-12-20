import { api } from '../core/api.js';
import { toast } from '../core/ui.js';
import { actionButton, badge, cell, createLoader, element, formatDate, formatMoney, renderTable,
    row, submitWith } from '../core/workspace.js';

const CARD_COLUMNS = ['Card', 'Use'];
const PENDING_COLUMNS = ['Date', 'For', 'Amount', ''];
const PAYMENT_TYPES = {
    DEPOSIT: 'Deposit',
    TRIP: 'Trip',
    RESERVATION_FEE: 'Reservation fee',
    ACCESSIBLE_BOOKING: 'Accessible booking',
    FINE: 'Parking fine',
    DAMAGE: 'Damage',
};

const MESSAGES = {
    loadFailed: 'We could not load your payments.',
    forbidden: 'This page is for riders. Your account has no cards or payments.',
    linkFailed: 'We could not link the card.',
    payFailed: 'We could not take the payment.',
    nothingOwed: 'You owe nothing.',
    pendingCaption: 'Payments you owe, oldest first',
    pay: 'Pay now',
    payLabel: (amount, type) => `Pay ${amount} for the ${type.toLowerCase()}`,
    paid: (amount) => `${amount} paid. You can ride again.`,
    noCards: 'You have no linked card yet. Link one to reserve and unlock e-bikes.',
    cardsCaption: 'Your linked cards',
    card: (last4) => `Card ending in ${last4}`,
    defaultCard: 'Default',
    otherCard: 'Not charged by default',
    linked: (last4) => `Card ending in ${last4} linked.`,
};

const content = document.querySelector('[data-content]');
const pendingBox = document.querySelector('[data-pending]');
const cardsBox = document.querySelector('[data-cards]');
const cardForm = document.querySelector('[data-card-form]');
const cardError = document.querySelector('[data-card-error]');
const cardSubmit = document.querySelector('[data-card-submit]');

/* ---------- Payments owed (US-15, BR8) ---------- */

function pendingRow(payment) {
    const amount = formatMoney(payment.amount);
    const type = PAYMENT_TYPES[payment.type] ?? payment.type;
    // 402: the sandbox declined it again; it stays pending.
    const pay = actionButton(MESSAGES.pay, MESSAGES.payLabel(amount, type),
            (button) => submitWith(button, null,
                    () => api.post(`/payments/${payment.id}/settle`),
                    async () => {
                        toast(MESSAGES.paid(amount), { tone: 'success' });
                        await load();
                    },
                    MESSAGES.payFailed)
                    .then((message) => message && toast(message, { tone: 'error' })),
            'primary');
    return row(cell(formatDate(payment.createdAt)), cell(type), cell(amount), cell(pay));
}

async function loadPending() {
    renderTable(pendingBox, await api.get('/payments/pending'), {
        empty: MESSAGES.nothingOwed,
        caption: MESSAGES.pendingCaption,
        columns: PENDING_COLUMNS,
        toRow: pendingRow,
    });
}

/* ---------- Cards (US-14) ---------- */

function cardRow(card) {
    return row(
        cell(MESSAGES.card(card.last4)),
        cell(card.isDefault ? badge(MESSAGES.defaultCard)
            : element('span', MESSAGES.otherCard, 'workspace-muted')));
}

async function loadCards() {
    renderTable(cardsBox, await api.get('/payment-methods'), {
        empty: MESSAGES.noCards,
        caption: MESSAGES.cardsCaption,
        columns: CARD_COLUMNS,
        toRow: cardRow,
    });
}

const load = createLoader({
    content,
    load: () => Promise.all([loadPending(), loadCards()]),
    forbidden: MESSAGES.forbidden,
    failed: MESSAGES.loadFailed,
});

cardForm.addEventListener('submit', (event) => {
    event.preventDefault();
    submitWith(cardSubmit, cardError,
            () => api.post('/payment-methods', { cardToken: cardForm.elements.cardToken.value }),
            async (card) => {
                toast(MESSAGES.linked(card.last4), { tone: 'success' });
                await load();
            },
            MESSAGES.linkFailed);
});

load();