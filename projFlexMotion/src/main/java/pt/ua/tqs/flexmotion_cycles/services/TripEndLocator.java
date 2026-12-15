package pt.ua.tqs.flexmotion_cycles.services;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import pt.ua.tqs.flexmotion_cycles.config.TripProperties;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;

/** Decides where a lock closed at a position ends a trip (BR9, BR11). */
@Component
public class TripEndLocator {

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final TripProperties tripProperties;

    public TripEndLocator(StationRepository stationRepository,
            VehicleRepository vehicleRepository, TripProperties tripProperties) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.tripProperties = tripProperties;
    }

    /**
     * The closest conventional station with a free dock within the dock radius (BR9); otherwise
     * the closest full station whose overflow zone holds the position (BR11). Empty: the vehicle
     * is outside every dock and valid overflow zone, so the trip keeps running (BR9, BR10).
     */
    public Optional<TripEndPlace> locate(GeoPoint position) {
        List<Station> byDistance = stationRepository.findByType(StationType.CONVENTIONAL)
                .stream()
                .sorted(Comparator.comparingDouble(station -> distance(station, position)))
                .toList();
        return freeDock(byDistance, position).or(() -> overflowZone(byDistance, position));
    }

    private Optional<TripEndPlace> freeDock(List<Station> byDistance, GeoPoint position) {
        double dockRadius = tripProperties.dockRadiusMeters();
        return byDistance.stream()
                .filter(station -> distance(station, position) <= dockRadius)
                .filter(station -> !isFull(station))
                .findFirst()
                .map(station -> new TripEndPlace(station, false));
    }

    private Optional<TripEndPlace> overflowZone(List<Station> byDistance, GeoPoint position) {
        return byDistance.stream()
                .filter(station -> station.isInOverflowZone(position))
                .filter(this::isFull)
                .findFirst()
                .map(station -> new TripEndPlace(station, true));
    }

    /** BR11: 100 % capacity, every dock taken (19 of 20 = not full, 20 of 20 = full). */
    private boolean isFull(Station station) {
        return vehicleRepository.countByStationAndStatusNotIn(station,
                StationAvailabilityService.NOT_DOCKED) >= station.getCapacity();
    }

    private static double distance(Station station, GeoPoint position) {
        return station.getLocation().distanceMetersTo(position);
    }
}
