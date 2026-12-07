package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;

/** A booking of an accessible vehicle: local day and times of Vale Claro (US-16). */
public record AccessibleBookingRequest(@NotBlank String vehicleCode,
        @NotNull Long returnStationId, @NotNull LocalDate day, @NotNull LocalTime start,
        @NotNull LocalTime end) {
}
