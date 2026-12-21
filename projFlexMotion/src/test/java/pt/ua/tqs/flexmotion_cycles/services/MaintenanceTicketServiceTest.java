package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageReportRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TechnicianNotEligibleException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TicketCloseNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TripNotFoundException;

@ExtendWith(MockitoExtension.class)
class MaintenanceTicketServiceTest {

    private static final String USERNAME = "ines";
    private static final Long TRIP_ID = 7L;
    private static final String DESCRIPTION = "Broken brake lever";
    private static final Instant STARTED_AT = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant ENDED_AT = Instant.parse("2026-11-30T10:30:00Z");
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);
    private static final int MAX_TRIP_MINUTES = 90;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private BatterySwapTaskRepository batterySwapTaskRepository;

    private final Station central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
    private final Vehicle vehicle = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);

    @Test
    @Requirement("FM-38")
    void acceptsReportFiveMinutesAfterUnlockAndKeepsVehicleInUse() {
        activeTrip();
        when(maintenanceTicketRepository.save(any(MaintenanceTicket.class)))
                .then(returnsFirstArg());

        MaintenanceTicket ticket = serviceAt(STARTED_AT.plus(FIVE_MINUTES))
                .reportDamage(USERNAME, TRIP_ID, DESCRIPTION);

        assertThat(ticket.getOrigin()).isEqualTo(TicketOrigin.USER_REPORT);
        assertThat(ticket.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.IN_USE);
    }

    @Test
    @Requirement("FM-38")
    void refusesReportFiveMinutesAndOneSecondAfterUnlock() {
        activeTrip();
        MaintenanceTicketService service = serviceAt(STARTED_AT.plus(FIVE_MINUTES).plus(ONE_SECOND));

        assertThatThrownBy(() -> service.reportDamage(USERNAME, TRIP_ID, DESCRIPTION))
                .isInstanceOf(DamageReportRefusedException.class);
        verify(maintenanceTicketRepository, never()).save(any(MaintenanceTicket.class));
    }

    @Test
    @Requirement("FM-38")
    void acceptsReportFiveMinutesAfterTheTripEndsAndMovesVehicleToMaintenance() {
        endedTrip();

        serviceAt(ENDED_AT.plus(FIVE_MINUTES)).reportDamage(USERNAME, TRIP_ID, DESCRIPTION);

        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-38")
    void refusesReportFiveMinutesAndOneSecondAfterTheTripEnds() {
        endedTrip();
        MaintenanceTicketService service =
                serviceAt(ENDED_AT.plus(FIVE_MINUTES).plus(ONE_SECOND));

        assertThatThrownBy(() -> service.reportDamage(USERNAME, TRIP_ID, DESCRIPTION))
                .isInstanceOf(DamageReportRefusedException.class);
    }

    @Test
    @Requirement("FM-38")
    void refusesReportOnAnotherUsersTrip() {
        when(tripRepository.findByIdAndUsername(TRIP_ID, "bruno")).thenReturn(Optional.empty());
        MaintenanceTicketService service = serviceAt(STARTED_AT);

        assertThatThrownBy(() -> service.reportDamage("bruno", TRIP_ID, DESCRIPTION))
                .isInstanceOf(TripNotFoundException.class);
    }

    @Test
    @Requirement("FM-38")
    void staffTicketMovesAvailableVehicleToMaintenance() {
        when(vehicleRepository.findByCode("EB-01")).thenReturn(Optional.of(vehicle));
        when(maintenanceTicketRepository.save(any(MaintenanceTicket.class)))
                .then(returnsFirstArg());

        MaintenanceTicket ticket = serviceAt(STARTED_AT).openByStaff("EB-01", DESCRIPTION);

        assertThat(ticket.getOrigin()).isEqualTo(TicketOrigin.STAFF);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @Test
    @Requirement("FM-38")
    void listsTheOpenTicketsDueFirst() {
        MaintenanceTicket dueFirst = MaintenanceTicket.forStaff(vehicle, DESCRIPTION,
                STARTED_AT, Duration.ofHours(48));
        when(maintenanceTicketRepository.findByStatusOrderByDeadlineAscIdAsc(TicketStatus.OPEN))
                .thenReturn(List.of(dueFirst));

        assertThat(serviceAt(STARTED_AT).openTickets()).containsExactly(dueFirst);
    }

    /** Only operators can be assigned a ticket, so only they are offered. */
    @Test
    @Requirement("FM-38")
    void offersTheOperatorsAsTechnicians() {
        User bruno = user("bruno@flexmotion.test", Role.OPERATOR);
        when(userRepository.findByRoleOrderByNameAscEmailAsc(Role.OPERATOR))
                .thenReturn(List.of(bruno));

        assertThat(serviceAt(STARTED_AT).technicians()).containsExactly(bruno);
    }

    @Test
    @Requirement("FM-38")
    void assignsAnOperatorAsTechnician() {
        MaintenanceTicket ticket = staffTicketWithId(1L);
        User bruno = user("bruno@flexmotion.test", Role.OPERATOR);
        when(userRepository.findById(2L)).thenReturn(Optional.of(bruno));

        serviceAt(STARTED_AT).assignTechnician(1L, 2L);

        assertThat(ticket.getTechnician()).isSameAs(bruno);
    }

    @Test
    @Requirement("FM-38")
    void refusesTechnicianWhoIsNotAnOperator() {
        MaintenanceTicket ticket = staffTicketWithId(1L);
        when(userRepository.findById(3L))
                .thenReturn(Optional.of(user("ines@flexmotion.test", Role.END_USER)));
        MaintenanceTicketService service = serviceAt(STARTED_AT);

        assertThatThrownBy(() -> service.assignTechnician(1L, 3L))
                .isInstanceOf(TechnicianNotEligibleException.class);
        assertThat(ticket.getTechnician()).isNull();
    }

    @Test
    @Requirement("FM-38")
    void assignedTechnicianClosesTicketAndVehicleIsAvailable() {
        MaintenanceTicket ticket = staffTicketWithId(1L);
        ticket.assignTo(user("bruno@flexmotion.test", Role.OPERATOR));
        vehicle.setState(VehicleState.MAINTENANCE);

        serviceAt(ENDED_AT).close("bruno@flexmotion.test", 1L);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(ticket.getClosedAt()).isEqualTo(ENDED_AT);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.AVAILABLE);
    }

    @Test
    @Requirement("FM-38")
    void otherOperatorCannotCloseTicket() {
        MaintenanceTicket ticket = staffTicketWithId(1L);
        ticket.assignTo(user("bruno@flexmotion.test", Role.OPERATOR));
        MaintenanceTicketService service = serviceAt(ENDED_AT);

        assertThatThrownBy(() -> service.close("sofia@flexmotion.test", 1L))
                .isInstanceOf(TicketCloseNotAllowedException.class);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    }

    @Test
    @Requirement("FM-40")
    void closingTheTicketKeepsAVehicleWaitingForABatterySwapInMaintenance() {
        MaintenanceTicket ticket = staffTicketWithId(1L);
        ticket.assignTo(user("bruno@flexmotion.test", Role.OPERATOR));
        vehicle.setState(VehicleState.MAINTENANCE);
        when(batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN))
                .thenReturn(true);

        serviceAt(ENDED_AT).close("bruno@flexmotion.test", 1L);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    private MaintenanceTicket staffTicketWithId(Long id) {
        MaintenanceTicket ticket = MaintenanceTicket.forStaff(vehicle, DESCRIPTION, STARTED_AT,
                Duration.ofHours(48));
        when(maintenanceTicketRepository.findWithVehicleAndTechnicianById(id))
                .thenReturn(Optional.of(ticket));
        return ticket;
    }

    private static User user(String email, Role role) {
        User user = new User("Test", email, "hash", LocalDate.of(1990, 1, 1));
        user.changeRole(role);
        return user;
    }

    private void activeTrip() {
        Trip trip = new Trip(USERNAME, vehicle, STARTED_AT);
        trip.start(STARTED_AT, MAX_TRIP_MINUTES);
        vehicle.setState(VehicleState.IN_USE);
        when(tripRepository.findByIdAndUsername(TRIP_ID, USERNAME)).thenReturn(Optional.of(trip));
    }

    private void endedTrip() {
        Trip trip = new Trip(USERNAME, vehicle, STARTED_AT);
        trip.start(STARTED_AT, MAX_TRIP_MINUTES);
        ReflectionTestUtils.setField(trip, "endedAt", ENDED_AT);
        when(tripRepository.findByIdAndUsername(TRIP_ID, USERNAME)).thenReturn(Optional.of(trip));
    }

    private MaintenanceTicketService serviceAt(Instant now) {
        return new MaintenanceTicketService(tripRepository, vehicleRepository, userRepository,
                maintenanceTicketRepository,
                new MaintenanceProperties(Duration.ofHours(48), FIVE_MINUTES,
                        Duration.ofHours(8)),
                Clock.fixed(now, ZoneOffset.UTC), batterySwapTaskRepository,
                new VehicleUnavailability(eventPublisher));
    }
}