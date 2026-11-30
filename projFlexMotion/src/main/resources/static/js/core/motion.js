export const gsap = window.gsap;
const { ScrollTrigger, SplitText, CustomEase, Flip } = window;

const root = document.documentElement;
const tokens = getComputedStyle(root);

/** Media queries shared by all pages; use them with gsap.matchMedia(). */
export const MEDIA = {
    desktop: '(min-width: 960px)',
    mobile: '(max-width: 959px)',
    reduceMotion: '(prefers-reduced-motion: reduce)',
};

const reduceMotionQuery = window.matchMedia(MEDIA.reduceMotion);

function tokenNumber(name) {
    return parseFloat(tokens.getPropertyValue(name)) || 0;
}

function tokenSeconds(name) {
    return tokenNumber(name) / 1000;
}

/** "cubic-bezier(0.2, 0, 0, 1)" -> "0.2,0,0,1" (the format CustomEase expects). */
function bezierPoints(name) {
    const match = tokens.getPropertyValue(name).match(/cubic-bezier\(([^)]+)\)/);
    return match ? match[1].replace(/\s/g, '') : null;
}

export const DURATION = {
    quick: tokenSeconds('--motion-quick'),
    standard: tokenSeconds('--motion-standard'),
    slow: tokenSeconds('--motion-slow'),
};

const RISE = tokenNumber('--motion-rise');
const STAGGER = tokenSeconds('--motion-stagger');
const STAGGER_BUDGET = tokenSeconds('--motion-stagger-budget');
const SHAKE_DURATION = 0.36;
const SHAKE_DISTANCE = 10;
const COUNT_UP_DURATION = 1.4;
const REVEAL_START = 'top 88%';

const signatureEase = CustomEase && bezierPoints('--motion-ease');
const exitEase = CustomEase && bezierPoints('--motion-ease-exit');

export const EASE = {
    enter: signatureEase ? 'flex' : 'power3.out',
    exit: exitEase ? 'flex-exit' : 'power2.in',
    move: 'power2.inOut',
    ambient: 'sine.inOut',
};

if (gsap) {
    gsap.registerPlugin(...[ScrollTrigger, SplitText, CustomEase, Flip].filter(Boolean));
    if (signatureEase) {
        CustomEase.create('flex', signatureEase);
    }
    if (exitEase) {
        CustomEase.create('flex-exit', exitEase);
    }
    gsap.defaults({ duration: DURATION.standard, ease: EASE.enter });
} else {
    // GSAP did not load (offline, CDN blocked): show everything that waits for an animation.
    root.classList.remove('motion-ok');
}

/** True when animations should run (GSAP loaded and no reduced-motion preference). */
export function isMotionEnabled() {
    return Boolean(gsap) && !reduceMotionQuery.matches;
}

function toElements(targets, scope = document) {
    if (typeof targets === 'string') {
        return Array.from(scope.querySelectorAll(targets));
    }
    if (targets instanceof Element) {
        return [targets];
    }
    return Array.from(targets ?? []);
}

/** Final state without animation (used when motion is off). */
export function show(targets) {
    toElements(targets).forEach((element) => {
        element.style.visibility = 'visible';
        element.style.opacity = '1';
    });
}

/** Stagger between items that keeps the whole group under the stagger budget. */
export function budgetedStagger(count) {
    return Math.min(STAGGER, STAGGER_BUDGET / Math.max(count - 1, 1));
}

/** Entrance of the elements marked data-animate="enter": rise + fade, in DOM order. */
export function enterPage(scope = document) {
    const elements = toElements('[data-animate="enter"]', scope);
    if (!elements.length) {
        return null;
    }
    if (!isMotionEnabled()) {
        show(elements);
        return null;
    }
    return gsap.fromTo(elements, { autoAlpha: 0, y: RISE }, {
        autoAlpha: 1,
        y: 0,
        duration: DURATION.slow,
        stagger: budgetedStagger(elements.length),
        clearProps: 'transform',
    });
}

/** Elements marked data-reveal rise and fade in once, when they scroll into view. */
export function revealOnScroll(targets = '[data-reveal]', scope = document) {
    const elements = toElements(targets, scope);
    if (!elements.length) {
        return null;
    }
    if (!isMotionEnabled() || !ScrollTrigger) {
        show(elements);
        return null;
    }
    gsap.set(elements, { autoAlpha: 0, y: RISE });
    return ScrollTrigger.batch(elements, {
        start: REVEAL_START,
        once: true,
        onEnter: (batch) => gsap.to(batch, {
            autoAlpha: 1,
            y: 0,
            duration: DURATION.slow,
            stagger: budgetedStagger(batch.length),
            overwrite: true,
            clearProps: 'transform',
        }),
    });
}

/** Headline revealed line by line from behind a mask (SplitText). Returns the split. */
export function splitLines(element, vars = {}) {
    if (!element) {
        return null;
    }
    if (!isMotionEnabled() || !SplitText) {
        show(element);
        return null;
    }
    gsap.set(element, { autoAlpha: 1 });
    return SplitText.create(element, {
        type: 'lines',
        mask: 'lines',
        autoSplit: true,
        onSplit: (self) => gsap.from(self.lines, {
            yPercent: 110,
            duration: DURATION.slow * 1.5,
            stagger: budgetedStagger(self.lines.length) * 2,
            ...vars,
        }),
    });
}

/** Leaves the page with a short fade before navigating (exits are faster than entrances). */
export function leavePage(href) {
    const main = document.querySelector('main');
    if (!isMotionEnabled() || !main) {
        window.location.assign(href);
        return;
    }
    gsap.to(main, {
        autoAlpha: 0,
        y: -RISE / 2,
        duration: DURATION.quick,
        ease: EASE.exit,
        onComplete: () => window.location.assign(href),
    });
}

/** Undoes leavePage(), e.g. when the browser restores the page from its back/forward cache. */
export function resetPage() {
    const main = document.querySelector('main');
    if (gsap && main) {
        gsap.set(main, { clearProps: 'opacity,visibility,transform' });
    }
}

/** Error feedback: short horizontal shake (firm, no overshoot). */
export function shake(element) {
    if (!isMotionEnabled() || !element) {
        return null;
    }
    return gsap.to(element, {
        keyframes: { x: [0, -SHAKE_DISTANCE, SHAKE_DISTANCE, -SHAKE_DISTANCE / 2, 0] },
        duration: SHAKE_DURATION,
        ease: 'power1.inOut',
        clearProps: 'transform',
    });
}

/** Success feedback: the element pops in with a small overshoot. */
export function pop(element) {
    if (!element) {
        return null;
    }
    if (!isMotionEnabled()) {
        show(element);
        return null;
    }
    return gsap.fromTo(element, { autoAlpha: 0, scale: 0.6 },
            { autoAlpha: 1, scale: 1, ease: 'back.out(1.7)', clearProps: 'transform' });
}

/** Counts a number up to its value (e.g. KPIs). Shows the final value when motion is off. */
export function countUp(element, value, { decimals = 0 } = {}) {
    const format = new Intl.NumberFormat(root.lang || 'en', {
        minimumFractionDigits: decimals,
        maximumFractionDigits: decimals,
    });
    if (!isMotionEnabled()) {
        element.textContent = format.format(value);
        return null;
    }
    const snap = gsap.utils.snap(1 / 10 ** decimals);
    const counter = { value: 0 };
    return gsap.to(counter, {
        value,
        duration: COUNT_UP_DURATION,
        ease: 'power2.out',
        onUpdate: () => {
            element.textContent = format.format(snap(counter.value));
        },
    });
}

/**
 * Animates a layout change (filtering, sorting, adding or removing items) with Flip:
 * records the positions, runs change(), then moves every item from its old place.
 */
export function flipLayout(targets, change, vars = {}) {
    if (!isMotionEnabled() || !Flip) {
        change();
        return null;
    }
    const state = Flip.getState(targets);
    change();
    return Flip.from(state, {
        duration: DURATION.standard,
        ease: EASE.move,
        absolute: true,
        onEnter: (elements) => gsap.fromTo(elements, { autoAlpha: 0, scale: 0.96 },
                { autoAlpha: 1, scale: 1, duration: DURATION.standard }),
        onLeave: (elements) => gsap.to(elements,
                { autoAlpha: 0, scale: 0.96, duration: DURATION.quick, ease: EASE.exit }),
        ...vars,
    });
}

/** Recomputes ScrollTrigger positions after content changes the page height. */
export function refreshScroll() {
    ScrollTrigger?.refresh();
}