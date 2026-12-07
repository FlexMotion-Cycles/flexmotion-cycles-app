package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

class BatterySwapTaskTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-05T07:30:00Z");
    private static final Instant SWAPPED_AT = Instant.parse("2026-12-05T09:10:00Z");

    private final Vehicle vehicle = new Vehicle("TR-01", VehicleType.ADAPTED_TRICYCLE, 18, null);
    private final User bruno = new User("Bruno", "bruno@valeclaro.test", "hash",
            LocalDate.of(1988, 6, 1));

    @Test
    @Requirement("FM-40")
    void newTaskIsOpen() {
        BatterySwapTask task = new BatterySwapTask(vehicle, CREATED_AT);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.OPEN);
        assertThat(task.getVehicle()).isSameAs(vehicle);
        assertThat(task.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(task.getCompletedAt()).isNull();
        assertThat(task.getDoneBy()).isNull();
    }

    @Test
    @Requirement("FM-40")
    void recordingTheSwapMarksTheTaskDone() {
        BatterySwapTask task = new BatterySwapTask(vehicle, CREATED_AT);

        task.complete(bruno, SWAPPED_AT);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(task.getCompletedAt()).isEqualTo(SWAPPED_AT);
        assertThat(task.getDoneBy()).isSameAs(bruno);
    }

    @Test
    @Requirement("FM-40")
    void aDoneTaskCannotBeCompletedAgain() {
        BatterySwapTask task = new BatterySwapTask(vehicle, CREATED_AT);
        task.complete(bruno, SWAPPED_AT);

        assertThatThrownBy(() -> task.complete(bruno, SWAPPED_AT.plusSeconds(60)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(task.getCompletedAt()).isEqualTo(SWAPPED_AT);
    }
}
