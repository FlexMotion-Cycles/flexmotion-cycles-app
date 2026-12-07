package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Set;

import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** A station's rules of use as the client manager sees them (BR18). */
public record StationRulesDto(
        Long id,
        String name,
        StationType type,
        int dockCapacity,
        Set<VehicleType> allowedTypes) {

    static StationRulesDto from(Station station) {
        return new StationRulesDto(station.getId(), station.getName(), station.getType(),
                station.getDockCapacity(), station.getAllowedTypes());
    }
}
