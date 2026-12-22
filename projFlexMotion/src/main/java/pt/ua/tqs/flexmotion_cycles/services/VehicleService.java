package pt.ua.tqs.flexmotion_cycles.services;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.dto.VehicleRequest;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.BatterySwapPendingException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DuplicateVehicleCodeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.OpenMaintenanceTicketException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationFullException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;

/** Registration of fleet vehicles (US-03) and their lifecycle state changes (US-04). */
@Service
public class VehicleService {

    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleUnavailability unavailability;
    private final VehicleLifecycle lifecycle = new VehicleLifecycle();

    public VehicleService(VehicleRepository vehicleRepository,
            StationRepository stationRepository,
            BatterySwapTaskRepository batterySwapTaskRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleUnavailability unavailability) {
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.unavailability = unavailability;
    }

    /**
     * Registers a new vehicle, AVAILABLE at its station, after checking the US-03 rules.
     *
     * @throws DuplicateVehicleCodeException if the code is already registered
     * @throws StationNotFoundException if the station does not exist
     * @throws StationFullException if the station has no free dock
     */
    @Transactional
    public Vehicle registerVehicle(VehicleRequest request) {
        if (vehicleRepository.existsByCode(request.code())) {
            throw new DuplicateVehicleCodeException(request.code());
        }
        Station station = stationRepository.findById(request.stationId())
                .orElseThrow(() -> new StationNotFoundException(request.stationId()));
        long docked = vehicleRepository.countByStationId(station.getId());
        if (docked >= station.getDockCapacity()) {
            throw new StationFullException(station.getId());
        }
        return vehicleRepository.save(new Vehicle(request.code(), request.type(), station));
    }

    /**
     * Moves the vehicle to the given state if the lifecycle allows it (US-04). Out of service
     * (MAINTENANCE or REMOVED), its bookings are reallocated (BR23).
     */
    @Transactional
    public Vehicle changeState(Long id, VehicleState toState) {
        Vehicle vehicle = findVehicle(id);
        requireReadyForService(vehicle, toState);
        lifecycle.apply(vehicle, toState);
        if (toState == VehicleState.MAINTENANCE || toState == VehicleState.REMOVED) {
            unavailability.announce(vehicle);
        }
        return vehicleRepository.save(vehicle);
    }

    /**
     * Withdraws a vehicle from the fleet for good (US-04, C6): only from AVAILABLE or
     * MAINTENANCE, and its bookings are reallocated (BR23).
     */
    @Transactional
    public Vehicle remove(Long id) {
        return changeState(id, VehicleState.REMOVED);
    }

    /**
     * Takes an AVAILABLE vehicle out of service: it moves to MAINTENANCE (US-04) and its
     * bookings are reallocated (BR23).
     */
    @Transactional
    public Vehicle deactivate(Long id) {
        Vehicle vehicle = findVehicle(id);
        lifecycle.deactivate(vehicle);
        unavailability.announce(vehicle);
        return vehicleRepository.save(vehicle);
    }

    /**
     * Puts a vehicle in MAINTENANCE back into service: it moves to AVAILABLE (US-04), unless it
     * waits for a battery swap (BR15) or has an open maintenance ticket.
     */
    @Transactional
    public Vehicle activate(Long id) {
        Vehicle vehicle = findVehicle(id);
        requireReadyForService(vehicle, VehicleState.AVAILABLE);
        lifecycle.activate(vehicle);
        return vehicleRepository.save(vehicle);
    }

    /**
     * From MAINTENANCE to AVAILABLE only after the open battery swap is recorded (BR15) and the
     * open maintenance tickets are closed, as closing a ticket and recording a swap require.
     */
    private void requireReadyForService(Vehicle vehicle, VehicleState toState) {
        if (vehicle.getState() != VehicleState.MAINTENANCE || toState != VehicleState.AVAILABLE) {
            return;
        }
        if (batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN)) {
            throw new BatterySwapPendingException(vehicle.getCode());
        }
        if (maintenanceTicketRepository.existsByVehicleAndStatus(vehicle, TicketStatus.OPEN)) {
            throw new OpenMaintenanceTicketException(vehicle.getCode());
        }
    }

    private Vehicle findVehicle(Long id) {
        return vehicleRepository.findById(id)
                .orElseThrow(() -> new VehicleNotFoundException(String.valueOf(id)));
    }
}