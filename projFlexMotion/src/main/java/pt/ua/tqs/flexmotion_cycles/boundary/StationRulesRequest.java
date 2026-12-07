package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Set;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** A station's new dock capacity and allowed vehicle types; BR18 is checked by the service. */
public record StationRulesRequest(
        @NotNull Integer dockCapacity,
        @NotEmpty Set<@NotNull VehicleType> allowedTypes) {
}
