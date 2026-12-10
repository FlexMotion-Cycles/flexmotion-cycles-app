package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** A support need the client manager defines; BR19 is checked by the service. */
public record SupportNeedRequest(
        @NotBlank @Size(max = SupportNeed.NAME_MAX_LENGTH) String name,
        @NotNull Set<@NotNull VehicleType> eligibleTypes) {
}
