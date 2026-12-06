package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;

import pt.ua.tqs.flexmotion_cycles.domain.Reservation;

/**
 * Read model (US-13): one of the user's reservations and what is still owed for it.
 *
 * @param reservation the reservation, in any status, with its fixed fee (BR6)
 * @param pendingAmount fee still owed after a declined charge (BR8)
 */
public record ReservationSummary(Reservation reservation, BigDecimal pendingAmount) {

    /** BR8: the reservation is highlighted while its fee is still owed. */
    public boolean pending() {
        return pendingAmount.signum() > 0;
    }
}
