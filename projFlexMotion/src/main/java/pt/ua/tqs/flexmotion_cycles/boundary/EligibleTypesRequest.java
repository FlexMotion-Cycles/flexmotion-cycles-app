package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Set;

import jakarta.validation.constraints.NotNull;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** The accessible vehicle types a support need gives access to; BR19 is checked by the service. */
public record EligibleTypesRequest(@NotNull Set<@NotNull VehicleType> eligibleTypes) {
}
