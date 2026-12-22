package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;

/** An open battery-swap task (BR15) and where its vehicle is; no station while it is in use. */
public record OpenSwapTaskDto(Long id, String vehicleCode, VehicleStatus vehicleStatus,
        String station, int batteryLevel, Instant createdAt) {

    static OpenSwapTaskDto from(BatterySwapTask task) {
        Vehicle vehicle = task.getVehicle();
        return new OpenSwapTaskDto(task.getId(), vehicle.getCode(), vehicle.getStatus(),
                vehicle.getStation() == null ? null : vehicle.getStation().getName(),
                vehicle.getBatteryLevel(), task.getCreatedAt());
    }
}