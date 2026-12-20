package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;

/**
 * Read model of the operator dashboard (US-05): one snapshot of the fleet, of the open
 * maintenance tickets and of the open battery-swap tasks, taken at {@code generatedAt}.
 */
public record OperatorDashboard(Instant generatedAt, Map<VehicleStatus, Long> vehiclesByState,
        List<StationOccupancy> stations, List<FleetVehicle> vehicles,
        List<OpenTicketSummary> openTickets, List<BatterySwapTask> openSwapTasks) {
}