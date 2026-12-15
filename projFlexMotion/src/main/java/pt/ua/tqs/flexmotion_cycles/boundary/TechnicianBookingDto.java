package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;

import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;

/**
 * An accessible booking as the technicians of its hubs see it, with the passenger's health
 * data, so they can prepare (US-17).
 */
public record TechnicianBookingDto(AccessibleBookingDto booking, boolean usesWheelchair,
        List<String> supportNeeds, String notes) {

    static TechnicianBookingDto from(AccessibleBooking booking) {
        return new TechnicianBookingDto(AccessibleBookingDto.from(booking),
                booking.usesWheelchair(),
                booking.getSupportNeeds().stream().map(SupportNeed::getName).sorted().toList(),
                booking.getNotes());
    }
}
