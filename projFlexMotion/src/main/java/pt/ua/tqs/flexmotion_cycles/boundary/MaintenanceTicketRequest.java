package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.constraints.NotBlank;

public record MaintenanceTicketRequest(@NotBlank String vehicleCode,
        @NotBlank String description) {
}
