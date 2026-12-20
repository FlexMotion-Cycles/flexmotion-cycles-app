import { api } from '../core/api.js';
import { toast } from '../core/ui.js';
import { badge, cell, createLoader, element, renderTable, row, submitWith }
    from '../core/workspace.js';

const CARD_COLUMNS = ['Card', 'Use'];

const MESSAGES = {
    loadFailed: 'We could not load your payments.',
    forbidden: 'This page is for riders. Your account has no cards or payments.',
    linkFailed: 'We could not link the card.',
    noCards: 'You have no linked card yet. Link one to reserve and unlock e-bikes.',
    cardsCaption: 'Your linked cards',
    card: (last4) => `Card ending in ${last4}`,
    defaultCard: 'Default',
    otherCard: 'Not charged by default',
    linked: (last4) => `Card ending in ${last4} linked.`,
};

const content = document.querySelector('[data-content]');
const cardsBox = document.querySelector('[data-cards]');
const cardForm = document.querySelector('[data-card-form]');
const cardError = document.querySelector('[data-card-error]');
const cardSubmit = document.querySelector('[data-card-submit]');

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
    load: loadCards,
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