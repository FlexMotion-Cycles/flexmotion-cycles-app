package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;

import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;

/**
 * Read model (US-13): an ended trip with the payments that complete its breakdown.
 *
 * @param trip the ended trip, with its cost (unlock fee, minutes, reservation fee, overtime)
 * @param deposit the deposit held for the trip (BR16); null when none was held
 * @param fines the trip's improper parking fine plus recovery cost (BR10); 0.00 without one
 * @param pendingAmount sum still owed for the trip (BR8)
 */
public record PastTripSummary(Trip trip, Payment deposit, BigDecimal fines,
        BigDecimal pendingAmount) {

    /** BR8: the trip is highlighted while part of it is still owed. */
    public boolean pending() {
        return pendingAmount.signum() > 0;
    }
}
