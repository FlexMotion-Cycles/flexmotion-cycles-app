package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.services.ActiveTripSummary;


public record ActiveTripDto(Long id, String vehicleCode, TripStatus status, Instant requestedAt,
        Instant startedAt, TripCostDto runningCost) {

    static ActiveTripDto from(ActiveTripSummary summary) {
        Trip trip = summary.trip();
        return new ActiveTripDto(trip.getId(), trip.getVehicle().getCode(), trip.getStatus(),
                trip.getRequestedAt(), trip.getStartedAt(),
                TripCostDto.from(summary.runningCost()));
    }
}
