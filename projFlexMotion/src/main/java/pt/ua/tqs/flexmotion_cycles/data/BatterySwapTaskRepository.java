package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public interface BatterySwapTaskRepository extends JpaRepository<BatterySwapTask, Long> {

    boolean existsByVehicleAndStatus(Vehicle vehicle, TaskStatus status);

    Optional<BatterySwapTask> findByVehicleAndStatus(Vehicle vehicle, TaskStatus status);

    long countByVehicleCodeAndStatus(String vehicleCode, TaskStatus status);
    
    /** Tasks in the given status, the oldest first, with their vehicle and its station. */
    @EntityGraph(attributePaths = {"vehicle", "vehicle.station"})
    List<BatterySwapTask> findByStatusOrderByCreatedAtAscIdAsc(TaskStatus status);

    @Query("""
            SELECT t FROM BatterySwapTask t
            WHERE t.vehicle.status <> pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus.REMOVED
              AND t.createdAt < :end
              AND (t.completedAt IS NULL OR t.completedAt > :start)
            """)
    List<BatterySwapTask> findOverlapping(@Param("start") Instant start,
            @Param("end") Instant end);
}
