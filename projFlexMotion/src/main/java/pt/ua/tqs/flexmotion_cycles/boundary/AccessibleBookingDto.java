package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/**
 * An accessible booking as its owner sees it (US-16): the passenger's name only, never their
 * health data (US-17).
 */
public record AccessibleBookingDto(Long id, String vehicleCode, VehicleType vehicleType,
        String pickupHub, String returnHub, Instant startsAt, Instant endsAt,
        BookingStatus status, BigDecimal price, String passengerName, String reallocatedFrom,
        Instant reallocatedAt) {

    static AccessibleBookingDto from(AccessibleBooking booking) {
        return new AccessibleBookingDto(booking.getId(), booking.getVehicle().getCode(),
                booking.getVehicle().getType(), booking.getPickupStation().getName(),
                booking.getReturnStation().getName(), booking.getStartsAt(),
                booking.getEndsAt(), booking.getStatus(), booking.getPrice(),
                booking.getPassengerName(), booking.getReallocatedFrom(),
                booking.getReallocatedAt());
    }
}
