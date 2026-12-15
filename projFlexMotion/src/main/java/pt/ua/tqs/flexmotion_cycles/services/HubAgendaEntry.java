package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;

/**
 * Read model: one line of a hub technician's agenda (US-18), a pick-up at the booking's start
 * or an expected return at its end.
 *
 * @param overdue an expected return whose end has already passed, or a pick-up whose passenger
 *     can be marked as no-show because the wait after its start has passed (BR22)
 */
public record HubAgendaEntry(Kind kind, Instant time, AccessibleBooking booking,
        boolean overdue) {

    /** In this order when two lines share a time: a vehicle comes back before one goes out. */
    public enum Kind {
        RETURN,
        PICK_UP
    }

    static HubAgendaEntry pickUp(AccessibleBooking booking, boolean noShowAllowed) {
        return new HubAgendaEntry(Kind.PICK_UP, booking.getStartsAt(), booking, noShowAllowed);
    }

    static HubAgendaEntry returnOf(AccessibleBooking booking, Instant now) {
        return new HubAgendaEntry(Kind.RETURN, booking.getEndsAt(), booking,
                booking.getEndsAt().isBefore(now));
    }
}