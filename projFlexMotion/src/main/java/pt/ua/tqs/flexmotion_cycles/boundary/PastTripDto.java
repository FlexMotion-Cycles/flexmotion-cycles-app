package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.services.PastTripSummary;

public record PastTripDto(Long id, String vehicleCode, Instant startedAt, Instant endedAt,
        String endStationName, boolean endedInOverflow, TripCostDto cost,
        BigDecimal depositAmount, PaymentStatus depositStatus, BigDecimal fines,
        BigDecimal pendingAmount, boolean pending) {

    static PastTripDto from(PastTripSummary summary) {
        Trip trip = summary.trip();
        Payment deposit = summary.deposit();
        return new PastTripDto(trip.getId(), trip.getVehicle().getCode(), trip.getStartedAt(),
                trip.getEndedAt(), trip.getEndStation().getName(), trip.isEndedInOverflow(),
                TripCostDto.from(trip.getCost()),
                deposit == null ? null : deposit.getAmount(),
                deposit == null ? null : deposit.getStatus(),
                summary.fines(), summary.pendingAmount(), summary.pending());
    }
}
