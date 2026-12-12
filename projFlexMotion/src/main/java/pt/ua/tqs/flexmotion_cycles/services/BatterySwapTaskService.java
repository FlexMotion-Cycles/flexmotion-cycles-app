package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NoOpenBatterySwapTaskException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

/** Battery-swap tasks (US-22): opened by telemetry, closed when the swap is recorded (BR15). */
@Service
public class BatterySwapTaskService {

    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final Clock clock;
    private final VehicleUnavailability unavailability;
    private final VehicleLifecycle lifecycle = new VehicleLifecycle();

    public BatterySwapTaskService(BatterySwapTaskRepository batterySwapTaskRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, UserRepository userRepository,
            Clock clock, VehicleUnavailability unavailability) {
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.clock = clock;
        this.unavailability = unavailability;
    }

    /**
     * BR15, for the battery level telemetry just reported: below the minimum level the vehicle
     * has one open task and moves to MAINTENANCE, after its reservation and bookings are
     * reallocated (BR23). A vehicle in use moves at the end of its trip (TripService). Runs in
     * the caller's telemetry transaction.
     */
    public void onBatteryReported(Vehicle vehicle) {
        if (vehicle.getState() == VehicleState.REMOVED
                || vehicle.getBatteryLevel() >= BatteryRules.MIN_BATTERY_LEVEL) {
            return;
        }
        if (!batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN)) {
            batterySwapTaskRepository.save(new BatterySwapTask(vehicle, clock.instant()));
        }
        unavailability.moveToMaintenance(vehicle);
    }

    /**
     * Records the swap of the vehicle's open task. The vehicle returns to AVAILABLE only when it
     * is in MAINTENANCE and has no open maintenance ticket (BR15).
     *
     * @throws VehicleNotFoundException if no vehicle has this code
     * @throws NoOpenBatterySwapTaskException if the vehicle has no open task
     * @throws UserNotFoundException if the operator has no account
     */
    @Transactional
    public BatterySwapTask recordSwap(String operatorEmail, String vehicleCode) {
        Vehicle vehicle = vehicleRepository.findByCode(vehicleCode)
                .orElseThrow(() -> new VehicleNotFoundException(vehicleCode));
        BatterySwapTask task = batterySwapTaskRepository
                .findByVehicleAndStatus(vehicle, TaskStatus.OPEN)
                .orElseThrow(() -> new NoOpenBatterySwapTaskException(vehicleCode));
        User operator = userRepository.findByEmail(operatorEmail)
                .orElseThrow(() -> new UserNotFoundException(operatorEmail));
        task.complete(operator, clock.instant());
        if (vehicle.getState() == VehicleState.MAINTENANCE
                && !maintenanceTicketRepository.existsByVehicleAndStatus(vehicle,
                        TicketStatus.OPEN)) {
            lifecycle.apply(vehicle, VehicleState.AVAILABLE);
        }
        return task;
    }
}
