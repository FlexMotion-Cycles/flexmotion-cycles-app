import { DURATION, EASE, gsap, isMotionEnabled } from './motion.js';

const START_SCALE = 0.96;

const openers = new WeakMap();

export function openDialog(dialog) {
    openers.set(dialog, document.activeElement);
    dialog.showModal();
    if (isMotionEnabled()) {
        gsap.fromTo(dialog, { autoAlpha: 0, scale: START_SCALE },
                { autoAlpha: 1, scale: 1, clearProps: 'opacity,visibility,transform' });
    }
}

export function closeDialog(dialog) {
    if (!dialog.open) {
        return;
    }
    if (!isMotionEnabled()) {
        dialog.close();
        return;
    }
    gsap.to(dialog, {
        autoAlpha: 0,
        scale: START_SCALE,
        duration: DURATION.quick,
        ease: EASE.exit,
        onComplete: () => {
            dialog.close();
            gsap.set(dialog, { clearProps: 'opacity,visibility,transform' });
        },
    });
}

/** Call once per dialog. */
export function initDialog(dialog) {
    dialog.addEventListener('cancel', (event) => {
        event.preventDefault();
        closeDialog(dialog);
    });
    dialog.addEventListener('click', (event) => {
        if (event.target.closest('[data-dialog-close]')) {
            closeDialog(dialog);
        }
    });
    dialog.addEventListener('close', () => {
        // The opener may be gone (e.g. the list was redrawn): fall back to the main content.
        const opener = openers.get(dialog);
        (opener?.isConnected ? opener : document.querySelector('main'))?.focus();
    });
}