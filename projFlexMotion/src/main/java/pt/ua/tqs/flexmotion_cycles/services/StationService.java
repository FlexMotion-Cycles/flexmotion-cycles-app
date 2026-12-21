package pt.ua.tqs.flexmotion_cycles.services;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.dto.StationRequest;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidStationException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TechnicianNotEligibleException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

/** Registration of stations and accessible hubs (US-03) and the hubs' technicians (US-17). */
@Service
public class StationService {

    /** A station needs at least one dock (US-03). */
    static final int MIN_DOCK_CAPACITY = 1;

    /** Radius of the overflow zone of every conventional station (BR11). */
    private static final double CONVENTIONAL_OVERFLOW_RADIUS_METERS = 10.0;

    private final StationRepository stationRepository;
    private final UserRepository userRepository;

    public StationService(StationRepository stationRepository, UserRepository userRepository) {
        this.stationRepository = stationRepository;
        this.userRepository = userRepository;
    }

    /** The accessible hubs by name, each with its technicians (US-17). */
    @Transactional(readOnly = true)
    public List<Station> hubsWithTechnicians() {
        return stationRepository.findWithTechniciansByTypeOrderByNameAsc(StationType.ACCESSIBLE);
    }

    /**
     * Makes an operator a technician of an accessible hub, so they can see the passenger data
     * of its bookings (US-17). Assigning twice changes nothing.
     *
     * @throws StationNotFoundException if the station does not exist
     * @throws UserNotFoundException if the user does not exist
     * @throws InvalidStationException if the station is not an accessible hub
     * @throws TechnicianNotEligibleException if the user is not an operator
     */
    @Transactional
    public Station assignTechnician(Long stationId, Long userId) {
        Station hub = requireStationWithTechnicians(stationId);
        if (hub.getType() != StationType.ACCESSIBLE) {
            throw new InvalidStationException("Only accessible hubs have technicians");
        }
        User technician = requireUser(userId);
        if (technician.getRole() != Role.OPERATOR) {
            throw new TechnicianNotEligibleException(userId);
        }
        hub.addTechnician(technician);
        return stationRepository.save(hub);
    }

    /** Removes a technician from a hub; they no longer see its bookings' passenger data. */
    @Transactional
    public Station removeTechnician(Long stationId, Long userId) {
        Station hub = requireStationWithTechnicians(stationId);
        hub.removeTechnician(requireUser(userId));
        return stationRepository.save(hub);
    }

    private Station requireStationWithTechnicians(Long stationId) {
        return stationRepository.findWithTechniciansById(stationId)
                .orElseThrow(() -> new StationNotFoundException(stationId));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));
    }

    /**
     * Registers a station after checking the US-03 rules.
     *
     * @throws InvalidStationException if a rule is broken
     */
    public Station registerStation(StationRequest request) {
        if (request.dockCapacity() < MIN_DOCK_CAPACITY) {
            throw new InvalidStationException(
                    "Dock capacity must be at least " + MIN_DOCK_CAPACITY);
        }
        GeoPoint location = new GeoPoint(request.latitude(), request.longitude());
        Station station = switch (request.type()) {
            case CONVENTIONAL -> Station.conventional(request.name(), location,
                    request.dockCapacity(), CONVENTIONAL_OVERFLOW_RADIUS_METERS);
            case ACCESSIBLE -> accessibleHub(request, location);
        };
        return stationRepository.save(station);
    }

    private static Station accessibleHub(StationRequest request, GeoPoint location) {
        if (request.stepFreeAccess() == null) {
            throw new InvalidStationException(
                    "An accessible hub must state whether it has step-free access");
        }
        if (request.technicianFrom() == null || request.technicianTo() == null) {
            throw new InvalidStationException("An accessible hub must have technician hours");
        }
        if (!request.technicianTo().isAfter(request.technicianFrom())) {
            throw new InvalidStationException("Technician hours must end after they start");
        }
        return Station.accessible(request.name(), location, request.dockCapacity(),
                request.stepFreeAccess(), request.technicianFrom(), request.technicianTo());
    }
}