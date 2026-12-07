package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;

public record BatterySwapTaskDto(Long id, String vehicleCode, TaskStatus status,
        Instant createdAt, Instant completedAt) {

    public static BatterySwapTaskDto from(BatterySwapTask task) {
        return new BatterySwapTaskDto(task.getId(), task.getVehicle().getCode(),
                task.getStatus(), task.getCreatedAt(), task.getCompletedAt());
    }
}
