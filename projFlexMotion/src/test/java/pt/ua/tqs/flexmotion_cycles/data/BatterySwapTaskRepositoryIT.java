package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class BatterySwapTaskRepositoryIT {

    private static final Instant CREATED_AT = Instant.parse("2026-12-05T07:30:00Z");
    private static final Instant SWAPPED_AT = Instant.parse("2026-12-05T09:10:00Z");

    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final TestEntityManager entityManager;

    private Vehicle vehicle;
    private Vehicle otherVehicle;
    private User bruno;

    @Autowired
    BatterySwapTaskRepositoryIT(BatterySwapTaskRepository batterySwapTaskRepository,
            TestEntityManager entityManager) {
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.entityManager = entityManager;
    }

    @BeforeEach
    void setUp() {
        Station station = entityManager.persist(
                new Station("Swap Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicle = entityManager.persist(new Vehicle("EB-0101", VehicleType.E_BIKE, 19, station));
        otherVehicle = entityManager.persist(
                new Vehicle("EB-0102", VehicleType.E_BIKE, 19, station));
        bruno = entityManager.persist(new User("Bruno", "bruno.swap@valeclaro.test", "hash",
                LocalDate.of(1988, 6, 1)));
    }

    @Test
    @Requirement("FM-40")
    void findsTheOpenTaskOfTheVehicle() {
        BatterySwapTask task = entityManager.persist(new BatterySwapTask(vehicle, CREATED_AT));

        assertThat(batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .isTrue();
        assertThat(batterySwapTaskRepository.findByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .contains(task);
    }

    @Test
    @Requirement("FM-40")
    void aDoneTaskIsNotOpen() {
        BatterySwapTask task = new BatterySwapTask(vehicle, CREATED_AT);
        task.complete(bruno, SWAPPED_AT);
        entityManager.persist(task);

        assertThat(batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .isFalse();
        assertThat(batterySwapTaskRepository.findByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .isEmpty();
    }

    @Test
    @Requirement("FM-40")
    void ignoresTheTaskOfAnotherVehicle() {
        entityManager.persist(new BatterySwapTask(otherVehicle, CREATED_AT));

        assertThat(batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .isFalse();
    }

    @Test
    @Requirement("FM-40")
    void countsTheOpenTasksByVehicleCode() {
        BatterySwapTask done = new BatterySwapTask(vehicle, CREATED_AT);
        done.complete(bruno, SWAPPED_AT);
        entityManager.persist(done);
        entityManager.persist(new BatterySwapTask(vehicle, SWAPPED_AT.plusSeconds(3600)));
        entityManager.persist(new BatterySwapTask(otherVehicle, CREATED_AT));

        assertThat(batterySwapTaskRepository.countByVehicleCodeAndStatus("EB-0101",
                TaskStatus.OPEN)).isEqualTo(1);
        assertThat(batterySwapTaskRepository.countByVehicleCodeAndStatus("EB-0101",
                TaskStatus.DONE)).isEqualTo(1);
    }

    @Test
    @Requirement("FM-40")
    void keepsWhoRecordedTheSwapAndWhen() {
        BatterySwapTask task = new BatterySwapTask(vehicle, CREATED_AT);
        task.complete(bruno, SWAPPED_AT);
        Long id = entityManager.persistAndFlush(task).getId();
        entityManager.clear();

        BatterySwapTask stored = batterySwapTaskRepository.findById(id).orElseThrow();

        assertThat(stored.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(stored.getCompletedAt()).isEqualTo(SWAPPED_AT);
        assertThat(stored.getDoneBy().getEmail()).isEqualTo("bruno.swap@valeclaro.test");
    }

    @Test
    @Requirement("FM-42")
    void findsTheTasksOpenDuringThePeriod() {
        Instant start = SWAPPED_AT;
        Instant end = SWAPPED_AT.plus(Duration.ofHours(4));
        BatterySwapTask open = entityManager.persist(new BatterySwapTask(vehicle, CREATED_AT));
        BatterySwapTask doneAtStart = new BatterySwapTask(otherVehicle, CREATED_AT);
        doneAtStart.complete(bruno, start);
        entityManager.persist(doneAtStart);
        entityManager.persist(new BatterySwapTask(otherVehicle, end));
        entityManager.flush();

        List<BatterySwapTask> found = batterySwapTaskRepository.findOverlapping(start, end);

        assertThat(found).extracting(BatterySwapTask::getId).containsExactly(open.getId());
    }

    @Test
    @Requirement("FM-23")
    void findsTheOpenTasksOldestFirstWithTheirVehicleAndStation() {
        BatterySwapTask newest =
                entityManager.persist(new BatterySwapTask(vehicle, SWAPPED_AT));
        BatterySwapTask oldest =
                entityManager.persist(new BatterySwapTask(otherVehicle, CREATED_AT));
        BatterySwapTask done = new BatterySwapTask(vehicle, CREATED_AT);
        done.complete(bruno, SWAPPED_AT);
        entityManager.persist(done);
        entityManager.flush();
        entityManager.clear();

        List<BatterySwapTask> open =
                batterySwapTaskRepository.findByStatusOrderByCreatedAtAscIdAsc(TaskStatus.OPEN);

        assertThat(open).extracting(BatterySwapTask::getId)
                .containsExactly(oldest.getId(), newest.getId());
        assertThat(open).allSatisfy(task -> {
            assertThat(Hibernate.isInitialized(task.getVehicle())).isTrue();
            assertThat(Hibernate.isInitialized(task.getVehicle().getStation())).isTrue();
        });
    }
}
