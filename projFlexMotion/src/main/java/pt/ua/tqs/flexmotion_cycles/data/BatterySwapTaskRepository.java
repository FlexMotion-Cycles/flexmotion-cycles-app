package pt.ua.tqs.flexmotion_cycles.data;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public interface BatterySwapTaskRepository extends JpaRepository<BatterySwapTask, Long> {

    boolean existsByVehicleAndStatus(Vehicle vehicle, TaskStatus status);

    Optional<BatterySwapTask> findByVehicleAndStatus(Vehicle vehicle, TaskStatus status);

    long countByVehicleCodeAndStatus(String vehicleCode, TaskStatus status);
}
