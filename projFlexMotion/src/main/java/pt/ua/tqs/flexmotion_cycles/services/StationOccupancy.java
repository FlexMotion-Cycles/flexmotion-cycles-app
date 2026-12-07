package pt.ua.tqs.flexmotion_cycles.services;

import java.util.Map;

import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;

/** Read model: a station with the vehicles that take its docks, counted by state. */
public record StationOccupancy(Station station, Map<VehicleStatus, Long> dockedByState) {

    /** Docks taken, to compare with the station's dock capacity. */
    public long docked() {
        return dockedByState.values().stream().mapToLong(Long::longValue).sum();
    }
}