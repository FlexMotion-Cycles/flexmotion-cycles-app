package pt.ua.tqs.flexmotion_cycles.services;

import static java.util.stream.Collectors.groupingBy;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidVehicleTypeException;

@Service
@Transactional(readOnly = true)
public class StationAvailabilityService {

    /** Vehicles in these states do not occupy a dock. */
    static final Set<VehicleStatus> NOT_DOCKED =
            EnumSet.of(VehicleStatus.IN_USE, VehicleStatus.REMOVED);

    /** Accessible vehicles are booked ahead and prepared by the hub's technician. */
    private static final int ANY_BATTERY_LEVEL = 0;

    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;

    public StationAvailabilityService(StationRepository stationRepository,
            VehicleRepository vehicleRepository) {
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
    }

    /** Conventional stations with their free docks and unlockable e-bikes (BR4, BR19). */
    public List<StationAvailability> findConventionalStations() {
        return findStations(StationType.CONVENTIONAL, BatteryRules.MIN_BATTERY_LEVEL,
                ConventionalUseRules.CONVENTIONAL_TYPES);
    }

    /** Accessible hubs with their bookable vehicles of every accessible type (US-16). */
    public List<StationAvailability> findAccessibleStations() {
        return findStations(StationType.ACCESSIBLE, ANY_BATTERY_LEVEL,
                VehicleType.accessibleTypes());
    }

    /** Accessible hubs with their bookable vehicles of one accessible type (US-16, BR19). */
    public List<StationAvailability> findAccessibleStations(VehicleType type) {
        if (!type.isAccessible()) {
            throw new InvalidVehicleTypeException(type + " is not an accessible vehicle type");
        }
        return findStations(StationType.ACCESSIBLE, ANY_BATTERY_LEVEL, List.of(type));
    }

    /** Every station of the type, listed even when none of its vehicles can be used. */
    private List<StationAvailability> findStations(StationType stationType, int minBatteryLevel,
            Collection<VehicleType> vehicleTypes) {
        Map<Long, List<Vehicle>> availableByStation = vehicleRepository
                .findAvailableWithoutOpenTicket(minBatteryLevel, vehicleTypes)
                .stream()
                .collect(groupingBy(vehicle -> vehicle.getStation().getId()));

        return stationRepository.findByType(stationType).stream()
                .map(station -> new StationAvailability(station, freeDocks(station),
                        availableByStation.getOrDefault(station.getId(), List.of())))
                .toList();
    }

    /** Never negative: a trip ended in the overflow zone can take a station over capacity (BR11). */
    private long freeDocks(Station station) {
        return Math.max(0, station.getCapacity()
                - vehicleRepository.countByStationAndStatusNotIn(station, NOT_DOCKED));
    }
}
