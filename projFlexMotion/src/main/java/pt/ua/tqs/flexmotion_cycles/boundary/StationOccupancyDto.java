package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Map;

import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.services.StationOccupancy;

public record StationOccupancyDto(Long id, String name, StationType type, int dockCapacity,
        long docked, Map<VehicleStatus, Long> dockedByState) {

    static StationOccupancyDto from(StationOccupancy occupancy) {
        Station station = occupancy.station();
        return new StationOccupancyDto(station.getId(), station.getName(), station.getType(),
                station.getDockCapacity(), occupancy.docked(), occupancy.dockedByState());
    }
}