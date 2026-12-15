package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.ReservationStatus;
import pt.ua.tqs.flexmotion_cycles.services.ReservationSummary;


public record ReservationSummaryDto(Long id, String vehicleCode, ReservationStatus status,
        Instant createdAt, Instant expiresAt, BigDecimal fee, BigDecimal pendingAmount,
        boolean pending, String reallocatedFrom, Instant reallocatedAt) {

    static ReservationSummaryDto from(ReservationSummary summary) {
        Reservation reservation = summary.reservation();
        return new ReservationSummaryDto(reservation.getId(), reservation.getVehicle().getCode(),
                reservation.getStatus(), reservation.getCreatedAt(), reservation.getExpiresAt(),
                reservation.getFee(), summary.pendingAmount(), summary.pending(),
                reservation.getReallocatedFrom(), reservation.getReallocatedAt());
    }
}
