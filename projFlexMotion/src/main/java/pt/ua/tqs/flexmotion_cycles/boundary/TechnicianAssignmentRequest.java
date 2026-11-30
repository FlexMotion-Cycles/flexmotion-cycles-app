package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.constraints.NotNull;

public record TechnicianAssignmentRequest(@NotNull Long technicianId) {
}
