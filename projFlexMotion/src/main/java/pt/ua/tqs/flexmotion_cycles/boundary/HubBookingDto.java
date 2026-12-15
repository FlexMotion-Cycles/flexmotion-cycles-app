package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;
import java.util.List;

import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.BatteryRules;

/**
 * A booking as the technicians of its hubs handle it (US-18): the vehicle's battery and the
 * passenger's support needs, to have both ready, and when the vehicle left and came back. A
 * battery below the fleet minimum is flagged (BR4). The health data is only sent to the
 * technicians of the booking's hubs (US-17).
 */
public record HubBookingDto(Long id, String vehicleCode, VehicleType vehicleType,
        int batteryLevel, boolean lowBattery, String pickupHub, String returnHub,
        Instant startsAt, Instant endsAt, BookingStatus status, String passengerName,
        boolean usesWheelchair, List<String> supportNeeds, String notes, Instant startedAt,
        Instant returnedAt, ReturnCondition returnCondition, boolean late) {

    static HubBookingDto from(AccessibleBooking booking) {
        return new HubBookingDto(booking.getId(), booking.getVehicle().getCode(),
                booking.getVehicle().getType(), booking.getVehicle().getBatteryLevel(),
                booking.getVehicle().getBatteryLevel() < BatteryRules.MIN_BATTERY_LEVEL,
                booking.getPickupStation().getName(), booking.getReturnStation().getName(),
                booking.getStartsAt(), booking.getEndsAt(), booking.getStatus(),
                booking.getPassengerName(), booking.usesWheelchair(),
                booking.getSupportNeeds().stream().map(SupportNeed::getName).sorted().toList(),
                booking.getNotes(), booking.getStartedAt(), booking.getReturnedAt(),
                booking.getReturnCondition(), booking.isLate());
    }
}