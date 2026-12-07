package pt.ua.tqs.flexmotion_cycles.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A battery swap the field team must do on a vehicle whose battery dropped below the critical
 * level (BR15). Docks do not charge vehicles, so the task stays OPEN until the swap is recorded.
 */
@Entity
@Table(name = "battery_swap_tasks")
public class BatterySwapTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TaskStatus status;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant completedAt;

    /** The operator who recorded the swap; null while the task is open. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "done_by_id")
    private User doneBy;

    protected BatterySwapTask() {
        // Required by JPA.
    }

    /** A new task starts OPEN. */
    public BatterySwapTask(Vehicle vehicle, Instant createdAt) {
        this.vehicle = vehicle;
        this.createdAt = createdAt;
        this.status = TaskStatus.OPEN;
    }

    /** Records the swap: the task is DONE, by this operator, at this time. */
    public void complete(User operator, Instant completedAt) {
        if (status == TaskStatus.DONE) {
            throw new IllegalStateException("Battery-swap task " + id + " is already done");
        }
        this.status = TaskStatus.DONE;
        this.doneBy = operator;
        this.completedAt = completedAt;
    }

    public Long getId() {
        return id;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public TaskStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public User getDoneBy() {
        return doneBy;
    }
}
