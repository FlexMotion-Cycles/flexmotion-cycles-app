package pt.ua.tqs.flexmotion_cycles.boundary;

import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** An accessible vehicle type and who it suits (US-16). */
public record AccessibleVehicleTypeDto(VehicleType type, String description) {

    static AccessibleVehicleTypeDto from(VehicleType type) {
        return new AccessibleVehicleTypeDto(type, type.getDescription());
    }
}
