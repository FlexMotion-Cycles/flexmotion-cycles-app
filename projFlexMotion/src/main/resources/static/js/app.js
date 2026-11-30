
import { enterPage, isMotionEnabled, leavePage, resetPage, revealOnScroll } from './core/motion.js';
import { initHeader } from './core/ui.js';

function isPlainLeftClick(event) {
    return event.button === 0 && !event.metaKey && !event.ctrlKey && !event.shiftKey
            && !event.altKey;
}

/** Only links to another page of this site get the leave transition. */
function leadsToAnotherPage(link) {
    if (link.target && link.target !== '_self') {
        return false;
    }
    if (link.hasAttribute('download') || link.dataset.noTransition !== undefined) {
        return false;
    }
    const url = new URL(link.href, window.location.href);
    if (url.origin !== window.location.origin) {
        return false;
    }
    const samePage = url.pathname === window.location.pathname
            && url.search === window.location.search;
    return !samePage;
}

function initPageTransitions() {
    document.addEventListener('click', (event) => {
        const link = event.target.closest('a[href]');
        if (!link || event.defaultPrevented || !isPlainLeftClick(event)
                || !isMotionEnabled() || !leadsToAnotherPage(link)) {
            return;
        }
        event.preventDefault();
        leavePage(link.href);
    });
    // The back button may restore this page from memory in its faded-out state.
    window.addEventListener('pageshow', (event) => {
        if (event.persisted) {
            resetPage();
        }
    });
}

initHeader();
enterPage();
revealOnScroll();
initPageTransitions();