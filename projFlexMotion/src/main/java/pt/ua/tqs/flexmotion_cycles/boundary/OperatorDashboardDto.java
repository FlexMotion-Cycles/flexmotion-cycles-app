package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.services.OperatorDashboard;

public record OperatorDashboardDto(Instant generatedAt, Map<VehicleStatus, Long> vehiclesByState,
        List<StationOccupancyDto> stations, List<FleetVehicleDto> vehicles,
        List<OpenTicketDto> openTickets, List<OpenSwapTaskDto> openSwapTasks) {

    static OperatorDashboardDto from(OperatorDashboard dashboard) {
        return new OperatorDashboardDto(dashboard.generatedAt(), dashboard.vehiclesByState(),
                dashboard.stations().stream().map(StationOccupancyDto::from).toList(),
                dashboard.vehicles().stream().map(FleetVehicleDto::from).toList(),
                dashboard.openTickets().stream().map(OpenTicketDto::from).toList(),
                dashboard.openSwapTasks().stream().map(OpenSwapTaskDto::from).toList());
    }
}