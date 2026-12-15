package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;

import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;

/**
 * Read model (US-13): the user's trip in progress and what it costs so far.
 *
 * @param trip the trip, UNLOCK_REQUESTED or ACTIVE
 * @param runningCost cost up to now; null until the lock opens (BR7)
 * @param fines improper parking fine already charged on this trip (BR10); 0.00 without one
 */
public record ActiveTripSummary(Trip trip, TripCost runningCost, BigDecimal fines) {
}
