import { api } from '../core/api.js';
import {
    DURATION,
    EASE,
    MEDIA,
    countUp,
    gsap,
    isMotionEnabled,
    revealOnScroll,
    splitLines,
} from '../core/motion.js';

const UNAVAILABLE = '–';
const LIVE_ERROR_MESSAGE = 'Live numbers are not available right now.';

/** Scroll distance, in viewport heights, to go from one step to the next while pinned. */
const VIEWPORTS_PER_STEP = 0.7;
/** Seconds the steps take to catch up with the scrollbar (smooths fast scrolling). */
const SCRUB_SMOOTHING = 0.6;
/** Opacity of the steps not reached yet. */
const STEP_DIMMED_OPACITY = 0.4;
/** Part of the scroll between two steps used to light up the next one. */
const STEP_FADE = 0.5;

/** Fleet totals for the hero card, from the public list of stations. */
function totalsOf(stations) {
    return {
        stations: stations.length,
        ebikes: stations.reduce((sum, station) => sum + station.availableEbikes.length, 0),
        docks: stations.reduce((sum, station) => sum + station.freeDocks, 0),
    };
}

async function showLiveNumbers(card) {
    if (!card) {
        return;
    }
    const outputs = card.querySelectorAll('[data-live-stat]');
    try {
        const totals = totalsOf(await api.get('/stations'));
        outputs.forEach((output) => countUp(output, totals[output.dataset.liveStat]));
        card.classList.add('is-live');
    } catch {
        outputs.forEach((output) => {
            output.textContent = UNAVAILABLE;
        });
        card.querySelector('[data-live-note]').textContent = LIVE_ERROR_MESSAGE;
    } finally {
        card.setAttribute('aria-busy', 'false');
    }
}

/**
 * Desktop: the section stays pinned while the progress bar fills and each step lights up.
 * Snaps to the nearest step in the scroll direction, so it never stops between two steps.
 */
function pinSteps(section, steps) {
    const progress = section.querySelector('[data-how-progress]');
    const lastStep = steps.length - 1;
    const timeline = gsap.timeline({
        defaults: { ease: 'none' },
        scrollTrigger: {
            trigger: section,
            start: 'top top',
            end: () => `+=${window.innerHeight * VIEWPORTS_PER_STEP * lastStep}`,
            pin: true,
            scrub: SCRUB_SMOOTHING,
            snap: {
                snapTo: 'labelsDirectional',
                duration: { min: DURATION.quick, max: DURATION.slow },
                ease: EASE.move,
            },
            // Created after the reveals of app.js but above some of them: measure it first,
            // so the space the pin adds is counted in their positions.
            refreshPriority: 1,
        },
    });
    timeline.fromTo(progress, { scaleX: 0 }, { scaleX: 1, duration: lastStep }, 0);
    steps.forEach((step, index) => {
        timeline.addLabel(`step-${index + 1}`, index);
        if (index > 0) {
            timeline.fromTo(step, { opacity: STEP_DIMMED_OPACITY },
                    { opacity: 1, duration: STEP_FADE }, index - STEP_FADE);
        }
    });
}

function initSteps(section) {
    if (!section || !isMotionEnabled()) {
        return;
    }
    const steps = gsap.utils.toArray('[data-step]', section);
    // matchMedia undoes the pin (or the reveal) when the screen crosses the breakpoint.
    gsap.matchMedia().add({ desktop: MEDIA.desktop, mobile: MEDIA.mobile }, (context) => {
        if (context.conditions.desktop) {
            pinSteps(section, steps);
        } else {
            revealOnScroll(steps);
        }
    });
}

splitLines(document.querySelector('[data-hero-title]'));
showLiveNumbers(document.querySelector('[data-live]'));
initSteps(document.querySelector('[data-how]'));