package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.PricingProperties;
import pt.ua.tqs.flexmotion_cycles.data.ServicePolicyRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.ServicePolicy;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DockCapacityBelowDockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidStationException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaxTripDurationOutOfRangeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;

/**
 * Rules of use set by the client manager (US-23, BR18): the maximum trip duration and each
 * station's dock capacity and allowed vehicle types.
 */
@Service
public class RulesOfUseService {

    /** BR18: shortest maximum trip duration the client manager may set, in minutes. */
    public static final int SHORTEST_MAX_TRIP_MINUTES = 15;

    /** BR18: longest maximum trip duration the client manager may set, in minutes. */
    public static final int LONGEST_MAX_TRIP_MINUTES = 240;

    private final ServicePolicyRepository servicePolicyRepository;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final PricingProperties pricing;
    private final Clock clock;

    public RulesOfUseService(ServicePolicyRepository servicePolicyRepository,
            StationRepository stationRepository, VehicleRepository vehicleRepository,
            PricingProperties pricing, Clock clock) {
        this.servicePolicyRepository = servicePolicyRepository;
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.pricing = pricing;
        this.clock = clock;
    }

    /** Every station by name, with the rules of use the client manager can change. */
    @Transactional(readOnly = true)
    public List<Station> stations() {
        return stationRepository.findAllByOrderByNameAsc();
    }

    /** The rules in force now; the configured maximum until the client manager sets one. */
    @Transactional(readOnly = true)
    public RulesOfUse currentRules() {
        return servicePolicyRepository
                .findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(clock.instant())
                .map(policy -> new RulesOfUse(policy.getMaxTripMinutes(), policy.getValidFrom()))
                .orElseGet(() -> new RulesOfUse(pricing.maxTripMinutes(), null));
    }

    /**
     * BR18: sets the maximum trip duration (15 to 240 minutes) from now on. Trips whose lock
     * opened before keep the maximum they started with.
     *
     * @throws MaxTripDurationOutOfRangeException if it is outside 15 to 240 minutes
     */
    @Transactional
    public RulesOfUse changeMaxTripMinutes(int maxTripMinutes) {
        if (maxTripMinutes < SHORTEST_MAX_TRIP_MINUTES
                || maxTripMinutes > LONGEST_MAX_TRIP_MINUTES) {
            throw new MaxTripDurationOutOfRangeException(maxTripMinutes,
                    SHORTEST_MAX_TRIP_MINUTES, LONGEST_MAX_TRIP_MINUTES);
        }
        ServicePolicy policy =
                servicePolicyRepository.save(new ServicePolicy(maxTripMinutes, clock.instant()));
        return new RulesOfUse(policy.getMaxTripMinutes(), policy.getValidFrom());
    }

    /** BR18: the maximum trip duration in force at the given instant. */
    @Transactional(readOnly = true)
    public int maxTripMinutesAt(Instant instant) {
        return servicePolicyRepository
                .findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(instant)
                .map(ServicePolicy::getMaxTripMinutes)
                .orElse(pricing.maxTripMinutes());
    }

    /**
     * BR18: sets a station's dock capacity and allowed vehicle types. The capacity cannot be
     * below one dock nor below the vehicles docked there now.
     *
     * @throws StationNotFoundException if the station does not exist
     * @throws InvalidStationException if the capacity is below one dock or a type is outside
     *     the station's service
     * @throws DockCapacityBelowDockedException if the capacity is below the vehicles docked
     */
    @Transactional
    public Station changeStationRules(Long stationId, int dockCapacity,
            Set<VehicleType> allowedTypes) {
        Station station = stationRepository.findById(stationId)
                .orElseThrow(() -> new StationNotFoundException(stationId));
        if (dockCapacity < StationService.MIN_DOCK_CAPACITY) {
            throw new InvalidStationException(
                    "Dock capacity must be at least " + StationService.MIN_DOCK_CAPACITY);
        }
        boolean accessibleHub = station.getType() == StationType.ACCESSIBLE;
        if (allowedTypes.stream().anyMatch(type -> type.isAccessible() != accessibleHub)) {
            throw new InvalidStationException(
                    "Allowed types must match the station's service (BR19)");
        }
        long docked = vehicleRepository.countByStationAndStatusNotIn(station,
                StationAvailabilityService.NOT_DOCKED);
        if (dockCapacity < docked) {
            throw new DockCapacityBelowDockedException(stationId, dockCapacity, docked);
        }
        station.changeRulesOfUse(dockCapacity, allowedTypes);
        return stationRepository.save(station);
    }
}