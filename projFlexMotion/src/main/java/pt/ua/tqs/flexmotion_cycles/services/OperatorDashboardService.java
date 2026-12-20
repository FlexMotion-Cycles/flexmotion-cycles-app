package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static java.util.stream.Collectors.groupingBy;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;

/** US-05: fleet status, open tickets and battery-swap tasks for the operations manager. */
@Service
public class OperatorDashboardService {

    /** BR15: a battery below this level (%) needs a swap. */
    public static final int CRITICAL_BATTERY_LEVEL = 20;

    /** Vehicles in these states take a dock at their station; IN_USE and REMOVED do not. */
    private static final Set<VehicleStatus> DOCKED_STATES = EnumSet.of(
            VehicleStatus.AVAILABLE, VehicleStatus.RESERVED, VehicleStatus.MAINTENANCE);

    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final MaintenanceProperties maintenanceProperties;
    private final Clock clock;

    public OperatorDashboardService(VehicleRepository vehicleRepository,
            StationRepository stationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            BatterySwapTaskRepository batterySwapTaskRepository,
            MaintenanceProperties maintenanceProperties, Clock clock) {
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.maintenanceProperties = maintenanceProperties;
        this.clock = clock;
    }

    /** One snapshot of the fleet, the open tickets and the open tasks, in one transaction. */
    @Transactional(readOnly = true)
    public OperatorDashboard dashboard() {
        Instant now = clock.instant();
        List<Vehicle> fleet = vehicleRepository.findAllByOrderByCodeAsc();

        Map<Long, List<Vehicle>> dockedByStation = fleet.stream()
                .filter(vehicle -> vehicle.getStation() != null
                        && DOCKED_STATES.contains(vehicle.getStatus()))
                .collect(groupingBy(vehicle -> vehicle.getStation().getId()));
        List<StationOccupancy> stations = stationRepository.findAllByOrderByNameAsc().stream()
                .map(station -> new StationOccupancy(station, countByState(
                        dockedByStation.getOrDefault(station.getId(), List.of()),
                        DOCKED_STATES)))
                .toList();

        List<OpenTicketSummary> openTickets = maintenanceTicketRepository
                .findByStatusOrderByDeadlineAscIdAsc(TicketStatus.OPEN).stream()
                .map(ticket -> new OpenTicketSummary(ticket, slaAlert(ticket, now)))
                .toList();

        return new OperatorDashboard(now,
                countByState(fleet, EnumSet.allOf(VehicleStatus.class)), stations,
                fleet.stream().map(OperatorDashboardService::fleetVehicleOf).toList(),
                openTickets,
                batterySwapTaskRepository.findByStatusOrderByCreatedAtAscIdAsc(TaskStatus.OPEN));
    }

    /**
     * BR24: a ticket without a technician raises an alert from {@code slaAlertLead} before its
     * deadline on (deadline - 8 h 00 min = alert, - 8 h 01 min = no alert), also once overdue.
     */
    private boolean slaAlert(MaintenanceTicket ticket, Instant now) {
        Instant alertFrom = ticket.getDeadline().minus(maintenanceProperties.slaAlertLead());
        return ticket.getTechnician() == null && !now.isBefore(alertFrom);
    }

    /** Battery comes from the latest reading; before the first one there is none to show. */
    private static FleetVehicle fleetVehicleOf(Vehicle vehicle) {
        if (vehicle.getLastTelemetryAt() == null) {
            return new FleetVehicle(vehicle, null, false);
        }
        int battery = vehicle.getBatteryLevel();
        return new FleetVehicle(vehicle, battery, battery < CRITICAL_BATTERY_LEVEL);
    }

    /** Vehicles per state, with every given state present (0 when no vehicle is in it). */
    private static Map<VehicleStatus, Long> countByState(Collection<Vehicle> vehicles,
            Set<VehicleStatus> states) {
        Map<VehicleStatus, Long> counts = new EnumMap<>(VehicleStatus.class);
        states.forEach(state -> counts.put(state, 0L));
        vehicles.forEach(vehicle -> counts.merge(vehicle.getStatus(), 1L, Long::sum));
        return counts;
    }
}