/**
 * Shared interface behaviour: site header (account area, mobile menu, hide on scroll),
 * toast messages and busy buttons. Pages import what they need from here.
 */
import { auth } from './auth.js';
import { DURATION, EASE, MEDIA, budgetedStagger, gsap, isMotionEnabled } from './motion.js';

const TOAST_VISIBLE_SECONDS = 4.5;
const HEADER_HIDE_AFTER_PX = 120;
const HEADER_SCROLLED_AFTER_PX = 8;

/** Shows a short message at the bottom of the screen. tone: info | success | error. */
export function toast(message, { tone = 'info' } = {}) {
    const region = document.querySelector('[data-toast-region]');
    if (!region) {
        return;
    }
    const item = document.createElement('div');
    item.className = `toast toast--${tone}`;
    item.textContent = message;
    region.append(item);
    if (!isMotionEnabled()) {
        window.setTimeout(() => item.remove(), TOAST_VISIBLE_SECONDS * 1000);
        return;
    }
    gsap.timeline({ onComplete: () => item.remove() })
            .from(item, { autoAlpha: 0, y: 16, duration: DURATION.standard })
            .to(item, { autoAlpha: 0, y: 8, duration: DURATION.quick, ease: EASE.exit },
                    `+=${TOAST_VISIBLE_SECONDS}`);
}

/** Puts a button in (or out of) its loading state while a request runs. */
export function setBusy(button, busy) {
    if (!button) {
        return;
    }
    button.disabled = busy;
    button.classList.toggle('is-busy', busy);
    button.setAttribute('aria-busy', String(busy));
}

function renderAccount(header, user) {
    const anonymous = header.querySelector('[data-account-anonymous]');
    const userArea = header.querySelector('[data-account-user]');
    if (!anonymous || !userArea) {
        return;
    }
    anonymous.hidden = Boolean(user);
    userArea.hidden = !user;
    if (user) {
        header.querySelector('[data-account-name]').textContent = user.name;
        header.querySelector('[data-account-initial]').textContent = user.name.charAt(0);
    } else {
        anonymous.setAttribute('href', auth.loginUrl());
    }
}

const RIDER_ROLE = 'END_USER';

/**
 * Links marked data-requires-role="ROLE" are shown only to users with that role; links marked
 * data-rider-only are shown to visitors and riders, never to staff.
 */
function renderRoleLinks(header, user) {
    header.querySelectorAll('[data-rider-only]').forEach((item) => {
        item.hidden = Boolean(user) && user.role !== RIDER_ROLE;
    });
    header.querySelectorAll('[data-requires-role]').forEach((item) => {
        item.hidden = item.dataset.requiresRole !== user?.role;
    });
}

function initAccount(header) {
    renderAccount(header, auth.currentUser());
    renderRoleLinks(header, auth.currentUser());
    auth.onChange((user) => {
        renderAccount(header, user);
        renderRoleLinks(header, user);
    });
    header.querySelector('[data-logout]')?.addEventListener('click', () => {
        auth.logout();
        toast('You are logged out.');
    });
}

function initMobileMenu(header) {
    const toggle = header.querySelector('[data-nav-toggle]');
    const nav = header.querySelector('#site-nav');
    if (!toggle || !nav) {
        return;
    }
    const items = nav.querySelectorAll('li, [data-account]');

    const setOpen = (open) => {
        toggle.setAttribute('aria-expanded', String(open));
        if (open) {
            nav.classList.add('is-open');
            if (isMotionEnabled()) {
                gsap.fromTo(nav, { autoAlpha: 0, y: -8 }, { autoAlpha: 1, y: 0 });
                gsap.fromTo(items, { autoAlpha: 0, y: 12 },
                        { autoAlpha: 1, y: 0, stagger: budgetedStagger(items.length) });
            }
            return;
        }
        if (!isMotionEnabled()) {
            nav.classList.remove('is-open');
            return;
        }
        gsap.to(nav, {
            autoAlpha: 0,
            y: -8,
            duration: DURATION.quick,
            ease: EASE.exit,
            onComplete: () => {
                nav.classList.remove('is-open');
                gsap.set([nav, ...items], { clearProps: 'all' });
            },
        });
    };
    const isOpen = () => toggle.getAttribute('aria-expanded') === 'true';

    toggle.addEventListener('click', () => setOpen(!isOpen()));
    document.addEventListener('keydown', (event) => {
        if (event.key === 'Escape' && isOpen()) {
            setOpen(false);
            toggle.focus();
        }
    });
    // Back to desktop: the menu is always visible there, so reset the mobile state.
    window.matchMedia(MEDIA.desktop).addEventListener('change', (event) => {
        if (event.matches && isOpen()) {
            toggle.setAttribute('aria-expanded', 'false');
            nav.classList.remove('is-open');
            if (gsap) {
                gsap.set([nav, ...items], { clearProps: 'all' });
            }
        }
    });
    return isOpen;
}

/** The header slides away while scrolling down and comes back when scrolling up. */
function initScrollBehaviour(header, isMenuOpen) {
    const { ScrollTrigger } = window;
    if (!gsap || !ScrollTrigger) {
        return;
    }
    ScrollTrigger.create({
        start: HEADER_SCROLLED_AFTER_PX,
        end: 'max',
        toggleClass: { targets: header, className: 'is-scrolled' },
    });
    if (!isMotionEnabled()) {
        return;
    }
    const showHeader = gsap.from(header, {
        yPercent: -100,
        paused: true,
        duration: DURATION.standard,
    }).progress(1);
    // Decide from the real scroll position too: a resize or reload also fires onUpdate.
    const nearTop = (self) => self.scroll() < HEADER_HIDE_AFTER_PX;
    ScrollTrigger.create({
        start: 0,
        end: 'max',
        onUpdate: (self) => {
            if (self.direction === -1 || nearTop(self) || isMenuOpen?.()) {
                showHeader.play();
            } else {
                showHeader.reverse();
            }
        },
        onRefresh: (self) => {
            if (nearTop(self)) {
                showHeader.progress(1);
            }
        },
    });
    // Keyboard users must always see where the focus is.
    header.addEventListener('focusin', () => showHeader.play());
}

export function initHeader() {
    const header = document.querySelector('[data-site-header]');
    if (!header) {
        return;
    }
    initAccount(header);
    const isMenuOpen = initMobileMenu(header);
    initScrollBehaviour(header, isMenuOpen);
}