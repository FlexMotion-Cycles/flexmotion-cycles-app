package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;

import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/**
 * An accessible vehicle type, who it suits (US-16) and the support needs that give access to
 * it (US-17).
 */
public record AccessibleVehicleTypeDto(VehicleType type, String description,
        List<SupportNeedOptionDto> supportNeeds) {

    static AccessibleVehicleTypeDto from(VehicleType type, List<SupportNeed> needs) {
        return new AccessibleVehicleTypeDto(type, type.getDescription(),
                needs.stream().map(SupportNeedOptionDto::from).toList());
    }
}
