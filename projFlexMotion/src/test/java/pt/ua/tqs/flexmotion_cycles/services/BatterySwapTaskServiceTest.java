package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.BatterySwapProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NoOpenBatterySwapTaskException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

@ExtendWith(MockitoExtension.class)
class BatterySwapTaskServiceTest {

    /** BR15 critical level: 19 % needs a swap, 20 % does not. */
    private static final int CRITICAL_LEVEL = 20;
    private static final Instant NOW = Instant.parse("2026-12-05T07:30:00Z");
    private static final String CODE = "EB-01";
    private static final String BRUNO = "bruno@valeclaro.test";

    @Mock
    private BatterySwapTaskRepository batterySwapTaskRepository;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private UserRepository userRepository;

    private BatterySwapTaskService service;

    @BeforeEach
    void setUp() {
        service = new BatterySwapTaskService(batterySwapTaskRepository,
                maintenanceTicketRepository, vehicleRepository, userRepository,
                new BatterySwapProperties(CRITICAL_LEVEL), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // ---------- Telemetry: opening the task (BR15) ----------

    @Test
    @Requirement("FM-40")
    void batteryAtNineteenOpensATaskAndMovesTheVehicleToMaintenance() {
        Vehicle vehicle = vehicleIn(VehicleState.AVAILABLE, 19);

        service.onBatteryReported(vehicle);

        BatterySwapTask task = savedTask();
        assertThat(task.getVehicle()).isSameAs(vehicle);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.OPEN);
        assertThat(task.getCreatedAt()).isEqualTo(NOW);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void batteryAtTwentyOpensNoTask() {
        Vehicle vehicle = vehicleIn(VehicleState.AVAILABLE, 20);

        service.onBatteryReported(vehicle);

        verifyNoInteractions(batterySwapTaskRepository);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    @Requirement("FM-40")
    void aVehicleWithAnOpenTaskGetsNoSecondTask() {
        Vehicle vehicle = vehicleIn(VehicleState.MAINTENANCE, 15);
        when(batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .thenReturn(true);

        service.onBatteryReported(vehicle);

        verify(batterySwapTaskRepository, never()).save(any(BatterySwapTask.class));
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void anAvailableVehicleWithAnOpenTaskMovesToMaintenance() {
        // E.g. a reservation that expired after the task was opened.
        Vehicle vehicle = vehicleIn(VehicleState.AVAILABLE, 15);
        when(batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .thenReturn(true);

        service.onBatteryReported(vehicle);

        verify(batterySwapTaskRepository, never()).save(any(BatterySwapTask.class));
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void aVehicleInUseGetsATaskAndStaysInUseUntilTheEndOfTheTrip() {
        Vehicle vehicle = vehicleIn(VehicleState.IN_USE, 19);

        service.onBatteryReported(vehicle);

        assertThat(savedTask().getVehicle()).isSameAs(vehicle);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    @Requirement("FM-40")
    void aReservedVehicleGetsATaskAndKeepsItsState() {
        Vehicle vehicle = vehicleIn(VehicleState.RESERVED, 19);

        service.onBatteryReported(vehicle);

        assertThat(savedTask().getVehicle()).isSameAs(vehicle);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.RESERVED);
    }

    @Test
    @Requirement("FM-40")
    void aVehicleAlreadyInMaintenanceGetsATask() {
        Vehicle vehicle = vehicleIn(VehicleState.MAINTENANCE, 19);

        service.onBatteryReported(vehicle);

        assertThat(savedTask().getVehicle()).isSameAs(vehicle);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void aRemovedVehicleGetsNoTask() {
        Vehicle vehicle = vehicleIn(VehicleState.REMOVED, 5);

        service.onBatteryReported(vehicle);

        verifyNoInteractions(batterySwapTaskRepository);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.REMOVED);
    }

    @ParameterizedTest
    @EnumSource(VehicleType.class)
    @Requirement("FM-40")
    void everyVehicleTypeGetsATaskBelowTheCriticalLevel(VehicleType type) {
        Vehicle vehicle = new Vehicle("V-01", type, 19, null);

        service.onBatteryReported(vehicle);

        assertThat(savedTask().getVehicle()).isSameAs(vehicle);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    // ---------- Recording the swap ----------

    @Test
    @Requirement("FM-40")
    void recordingTheSwapClosesTheTaskAndTheVehicleIsAvailable() {
        Vehicle vehicle = knownVehicleIn(VehicleState.MAINTENANCE);
        BatterySwapTask task = openTaskOf(vehicle);
        User bruno = knownOperator();

        BatterySwapTask recorded = service.recordSwap(BRUNO, CODE);

        assertThat(recorded).isSameAs(task);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(task.getCompletedAt()).isEqualTo(NOW);
        assertThat(task.getDoneBy()).isSameAs(bruno);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    @Requirement("FM-40")
    void aVehicleWithAnOpenTicketStaysInMaintenanceAfterTheSwap() {
        Vehicle vehicle = knownVehicleIn(VehicleState.MAINTENANCE);
        BatterySwapTask task = openTaskOf(vehicle);
        knownOperator();
        when(maintenanceTicketRepository.existsByVehicleAndStatus(vehicle, TicketStatus.OPEN))
                .thenReturn(true);

        service.recordSwap(BRUNO, CODE);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void aVehicleInUseStaysInUseAfterTheSwap() {
        Vehicle vehicle = knownVehicleIn(VehicleState.IN_USE);
        BatterySwapTask task = openTaskOf(vehicle);
        knownOperator();

        service.recordSwap(BRUNO, CODE);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    @Requirement("FM-40")
    void recordingASwapWithoutAnOpenTaskIsRefused() {
        Vehicle vehicle = knownVehicleIn(VehicleState.MAINTENANCE);
        when(batterySwapTaskRepository.findByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.recordSwap(BRUNO, CODE))
                .isInstanceOf(NoOpenBatterySwapTaskException.class);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-40")
    void recordingASwapOfAnUnknownVehicleIsRefused() {
        when(vehicleRepository.findByCode(CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.recordSwap(BRUNO, CODE))
                .isInstanceOf(VehicleNotFoundException.class);
    }

    @Test
    @Requirement("FM-40")
    void recordingASwapWithoutAnOperatorAccountIsRefused() {
        Vehicle vehicle = knownVehicleIn(VehicleState.MAINTENANCE);
        BatterySwapTask task = openTaskOf(vehicle);
        when(userRepository.findByEmail(BRUNO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.recordSwap(BRUNO, CODE))
                .isInstanceOf(UserNotFoundException.class);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.OPEN);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    private static Vehicle vehicleIn(VehicleState state, int batteryLevel) {
        Vehicle vehicle = new Vehicle(CODE, VehicleType.E_BIKE, batteryLevel, null);
        vehicle.setState(state);
        return vehicle;
    }

    private Vehicle knownVehicleIn(VehicleState state) {
        Vehicle vehicle = vehicleIn(state, 15);
        when(vehicleRepository.findByCode(CODE)).thenReturn(Optional.of(vehicle));
        return vehicle;
    }

    private BatterySwapTask openTaskOf(Vehicle vehicle) {
        BatterySwapTask task = new BatterySwapTask(vehicle, NOW.minusSeconds(3600));
        when(batterySwapTaskRepository.findByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .thenReturn(Optional.of(task));
        return task;
    }

    private User knownOperator() {
        User bruno = new User("Bruno", BRUNO, "hash", LocalDate.of(1988, 6, 1));
        bruno.changeRole(Role.OPERATOR);
        when(userRepository.findByEmail(BRUNO)).thenReturn(Optional.of(bruno));
        return bruno;
    }

    private BatterySwapTask savedTask() {
        ArgumentCaptor<BatterySwapTask> captor = ArgumentCaptor.forClass(BatterySwapTask.class);
        verify(batterySwapTaskRepository).save(captor.capture());
        return captor.getValue();
    }
}
