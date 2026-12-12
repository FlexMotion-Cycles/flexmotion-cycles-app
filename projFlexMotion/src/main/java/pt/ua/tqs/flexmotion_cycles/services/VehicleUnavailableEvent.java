package pt.ua.tqs.flexmotion_cycles.services;

import java.util.Objects;

import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

/**
 * A vehicle can no longer serve its bookings: it was removed, taken out of service, reported
 * faulty or damaged, or its battery is low (BR23). Published inside the transaction that makes
 * it unavailable, so its bookings are reallocated in that same transaction.
 */
public record VehicleUnavailableEvent(Vehicle vehicle) {

    public VehicleUnavailableEvent {
        Objects.requireNonNull(vehicle, "vehicle");
    }
}
