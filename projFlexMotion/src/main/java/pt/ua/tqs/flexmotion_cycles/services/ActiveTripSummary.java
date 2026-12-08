package pt.ua.tqs.flexmotion_cycles.services;

import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;

/**
 * Read model (US-13): the user's trip in progress and what it costs so far.
 *
 * @param trip the trip, UNLOCK_REQUESTED or ACTIVE
 * @param runningCost cost up to now; null until the lock opens (BR7)
 */
public record ActiveTripSummary(Trip trip, TripCost runningCost) {
}
