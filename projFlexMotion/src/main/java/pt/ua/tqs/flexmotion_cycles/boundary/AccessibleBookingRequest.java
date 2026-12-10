package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import pt.ua.tqs.flexmotion_cycles.domain.Passenger;
import pt.ua.tqs.flexmotion_cycles.services.PassengerDetails;

/**
 * A booking of an accessible vehicle: local day and times of Vale Claro (US-16) and the
 * passenger with their support needs (US-17); BR19 is checked by the service.
 */
public record AccessibleBookingRequest(@NotBlank String vehicleCode,
        @NotNull Long returnStationId, @NotNull LocalDate day, @NotNull LocalTime start,
        @NotNull LocalTime end,
        @NotBlank @Size(max = Passenger.NAME_MAX_LENGTH) String passengerName,
        @NotNull Boolean usesWheelchair,
        @NotNull Set<@NotNull Long> supportNeedIds,
        @Size(max = Passenger.NOTES_MAX_LENGTH) String notes) {

    PassengerDetails passenger() {
        return new PassengerDetails(passengerName, usesWheelchair, supportNeedIds, notes);
    }
}
