package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.FleetVehicle;

/**
 * Battery, position and lastTelemetryAt are null until the vehicle's first reading. The id is
 * the one the vehicle state endpoints take (/api/vehicles/{id}/...).
 */
public record FleetVehicleDto(Long id, String code, VehicleType type, VehicleStatus status,
        String station, Integer batteryLevel, boolean lowBattery, Double latitude,
        Double longitude, Instant lastTelemetryAt) {

    static FleetVehicleDto from(FleetVehicle fleetVehicle) {
        Vehicle vehicle = fleetVehicle.vehicle();
        GeoPoint position = vehicle.getPosition();
        return new FleetVehicleDto(vehicle.getId(), vehicle.getCode(), vehicle.getType(),
                vehicle.getStatus(),
                vehicle.getStation() == null ? null : vehicle.getStation().getName(),
                fleetVehicle.batteryLevel(), fleetVehicle.lowBattery(),
                position == null ? null : position.latitude(),
                position == null ? null : position.longitude(),
                vehicle.getLastTelemetryAt());
    }
}