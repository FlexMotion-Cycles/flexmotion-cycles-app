package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.Mock;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TripCostCalculator;

/**
 * The repositories keep what is saved in memory, so the activity in progress finds the vehicles
 * the history created, as it does in the database.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DemoShowcaseSeederTest {

    private static final String FAKE = "fake";
    private static final String STRIPE = "stripe";
    private static final ApplicationArguments NO_ARGS = new DefaultApplicationArguments();
    private static final ZoneId ZONE = ZoneId.of("Europe/Lisbon");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final LocalDate PRESENTATION_DAY = TODAY.plusDays(1);
    private static final LocalTime LIVE_AT = LocalTime.of(10, 45);
    private static final Instant NOW = TODAY.atTime(15, 0).atZone(ZONE).toInstant();
    private static final Duration TICKET_SLA = Duration.ofHours(48);
    private static final Duration SLA_ALERT_LEAD = Duration.ofHours(8);
    private static final List<String> ACTIVE_TRIP_VEHICLES =
            List.of("EB-1001", "EB-1002", "EB-1003", "EB-1004", "CB-1001");

    @Mock
    private StationRepository stationRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PaymentMethodRepository paymentMethodRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private SupportNeedRepository supportNeedRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private AccessibleBookingRepository bookingRepository;

    @Mock
    private MaintenanceTicketRepository ticketRepository;

    @Mock
    private BatterySwapTaskRepository swapTaskRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private ObjectProvider<TaskScheduler> schedulers;

    @Mock
    private TaskScheduler scheduler;

    private final List<Station> stations = new ArrayList<>();
    private final Map<String, Vehicle> vehicles = new LinkedHashMap<>();
    private final Map<String, PaymentMethod> cards = new HashMap<>();
    private final List<Trip> trips = new ArrayList<>();
    private final List<AccessibleBooking> bookings = new ArrayList<>();
    private final List<MaintenanceTicket> tickets = new ArrayList<>();
    private final List<BatterySwapTask> swapTasks = new ArrayList<>();
    private User operator;

    @BeforeEach
    void keepSavedEntitiesInMemory() {
        operator = new User("Demo Operator", DemoDataSeeder.OPERATOR_EMAIL, "hash",
                DemoDataSeeder.BIRTH_DATE);
        operator.changeRole(Role.OPERATOR);
        when(userRepository.findByEmail(DemoDataSeeder.OPERATOR_EMAIL))
                .thenReturn(Optional.of(operator));
        when(passwordEncoder.encode(any())).thenReturn("hash");
        when(supportNeedRepository.findAllByOrderByNameAsc()).thenReturn(List.of(
                new SupportNeed("Help with the transfer from a wheelchair",
                        EnumSet.of(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE)),
                new SupportNeed("Rides in their own wheelchair",
                        EnumSet.of(VehicleType.WHEELCHAIR_BIKE))));

        when(stationRepository.saveAll(anyIterable())).thenAnswer(call -> {
            List<Station> saved = listOf(call.getArgument(0));
            stations.addAll(saved);
            return saved;
        });
        when(stationRepository.findAllByOrderByNameAsc()).thenAnswer(call -> List.copyOf(stations));
        when(vehicleRepository.saveAll(anyIterable())).thenAnswer(call -> {
            List<Vehicle> saved = listOf(call.getArgument(0));
            saved.forEach(vehicle -> vehicles.put(vehicle.getCode(), vehicle));
            return saved;
        });
        when(vehicleRepository.findByCode(anyString()))
                .thenAnswer(call -> Optional.ofNullable(vehicles.get(call.getArgument(0))));
        when(paymentMethodRepository.save(any())).thenAnswer(call -> {
            PaymentMethod card = call.getArgument(0);
            cards.put(card.getUsername(), card);
            return card;
        });
        when(paymentMethodRepository.findByUsernameAndDefaultMethodTrue(anyString()))
                .thenAnswer(call -> Optional.ofNullable(cards.get(call.getArgument(0))));
        when(tripRepository.save(any())).thenAnswer(call -> keep(trips, call.getArgument(0)));
        when(bookingRepository.save(any()))
                .thenAnswer(call -> keep(bookings, call.getArgument(0)));
        when(ticketRepository.save(any())).thenAnswer(call -> keep(tickets, call.getArgument(0)));
        when(swapTaskRepository.save(any()))
                .thenAnswer(call -> keep(swapTasks, call.getArgument(0)));
        when(reservationRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void seedsFiveStationsAndTwoHubsStaffedByTheDemoOperator() {
        withoutScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        assertThat(stations).hasSize(7).first()
                .extracting(Station::getName).isEqualTo(DemoShowcaseSeeder.MARKER_STATION);
        assertThat(stations.subList(5, 7))
                .allSatisfy(hub -> assertThat(
                        hub.isStaffedBy(DemoDataSeeder.OPERATOR_EMAIL)).isTrue());
    }

    @Test
    void seedsTwelveConventionalVehiclesAndFourteenOfEachAccessibleType() {
        withoutScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        assertThat(vehicles.values()).hasSize(54)
                .allSatisfy(vehicle -> assertThat(vehicle.getLastTelemetryAt()).isNotNull());
        assertThat(vehicles.values().stream().filter(vehicle -> !vehicle.getType()
                .isAccessible())).hasSize(12);
        for (VehicleType type : List.of(VehicleType.WHEELCHAIR_BIKE, VehicleType.HANDBIKE,
                VehicleType.ADAPTED_TRICYCLE)) {
            assertThat(vehicles.values().stream().filter(v -> v.getType() == type)).hasSize(14);
        }
    }

    @Test
    void seedsTheBackgroundRidersWithACardEachWhenPaymentsAreFake() {
        withoutScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        ArgumentCaptor<Iterable<User>> riders = ArgumentCaptor.captor();
        verify(userRepository).saveAll(riders.capture());
        assertThat(listOf(riders.getValue())).hasSize(DemoShowcaseSeeder.BACKGROUND_RIDERS)
                .allSatisfy(rider -> {
                    assertThat(rider.isEmailVerified()).isTrue();
                    assertThat(rider.getRole()).isEqualTo(Role.END_USER);
                });
        assertThat(cards).containsKeys(DemoShowcaseSeeder.riderEmail(1),
                DemoShowcaseSeeder.riderEmail(DemoShowcaseSeeder.BACKGROUND_RIDERS));
    }

    @Test
    void seedsTheEndedTripsAndTheClosedWorkOfTheLastSevenDays() {
        withoutScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        Instant weekAgo = TODAY.minusDays(DemoShowcaseSeeder.HISTORY_DAYS).atStartOfDay(ZONE)
                .toInstant();
        assertThat(trips.stream().filter(trip -> trip.getStatus() == TripStatus.ENDED))
                .hasSize(DemoShowcaseSeeder.ENDED_TRIPS)
                .allSatisfy(trip -> assertThat(trip.getRequestedAt()).isAfter(weekAgo)
                        .isBefore(TODAY.atStartOfDay(ZONE).toInstant()))
                .anySatisfy(trip -> assertThat(trip.getUsername())
                        .isEqualTo(DemoDataSeeder.RIDER_EMAIL));
        assertThat(bookings.stream().filter(b -> b.getStatus() == BookingStatus.COMPLETED))
                .hasSize(DemoShowcaseSeeder.COMPLETED_BOOKINGS);
        assertThat(tickets.stream().filter(ticket -> ticket.getStatus() == TicketStatus.CLOSED))
                .hasSize(DemoShowcaseSeeder.CLOSED_TICKETS);
        assertThat(swapTasks.stream().filter(task -> task.getStatus() == TaskStatus.DONE))
                .hasSize(DemoShowcaseSeeder.DONE_SWAP_TASKS);
        verify(reservationRepository, atLeast(
                DemoShowcaseSeeder.EXPIRED_RESERVATIONS)).save(any());
    }

    @Test
    void booksTheAccessibleVehiclesOnThePresentationDayFromTheFirstToTheLastStart() {
        withScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        List<AccessibleBooking> showcase = bookings.stream()
                .filter(booking -> booking.getStatus() == BookingStatus.CONFIRMED)
                .toList();
        assertThat(showcase).hasSize(12)
                .allSatisfy(booking -> assertThat(booking.getVehicle().getCode())
                        .isNotIn("WB-1001", "HB-1001", "AT-1001"));
        assertThat(showcase.getFirst().getStartsAt())
                .isEqualTo(PRESENTATION_DAY.atTime(11, 0).atZone(ZONE).toInstant());
        assertThat(showcase.getLast().getStartsAt())
                .isEqualTo(PRESENTATION_DAY.atTime(12, 40).atZone(ZONE).toInstant());
        assertThat(showcase.getFirst().getUsername()).isEqualTo(DemoDataSeeder.RIDER_EMAIL);
    }

    @Test
    void schedulesTheActivityInProgressForLiveAtOnThePresentationDay() {
        withScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        verify(scheduler).schedule(any(Runnable.class),
                eq(PRESENTATION_DAY.atTime(LIVE_AT).atZone(ZONE).toInstant()));
        assertThat(trips).noneMatch(trip -> trip.getStatus() == TripStatus.ACTIVE);
        assertThat(vehicles.values())
                .allSatisfy(vehicle -> assertThat(vehicle.getStatus())
                        .isEqualTo(VehicleStatus.AVAILABLE));
    }

    @Test
    void createsTheActivityInProgressWhenTheScheduledTimeComes() {
        withScheduler();
        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        scheduledTask().run();

        assertActivityInProgress();
    }

    @Test
    void createsTheActivityInProgressAtStartUpOnceLiveAtHasPassed() {
        withScheduler();

        seeder(FAKE, TODAY.minusDays(1)).run(NO_ARGS);

        verify(scheduler, never()).schedule(any(Runnable.class), any(Instant.class));
        assertActivityInProgress();
    }

    @Test
    void createsTheActivityInProgressAtStartUpWithoutAScheduler() {
        withoutScheduler();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        assertActivityInProgress();
    }

    @Test
    void leavesOutOfTheActivityAVehicleSomeoneIsUsing() {
        withScheduler();
        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);
        vehicles.get("EB-1001").startUse();

        scheduledTask().run();

        assertThat(trips.stream().filter(trip -> trip.getStatus() == TripStatus.ACTIVE))
                .extracting(trip -> trip.getVehicle().getCode())
                .containsExactlyInAnyOrder("EB-1002", "EB-1003", "EB-1004", "CB-1001");
        assertThat(vehicles.get("EB-1008").getStatus()).isEqualTo(VehicleStatus.REMOVED);
    }

    @Test
    void chargesNothingWhenPaymentsAreNotFake() {
        withoutScheduler();

        seeder(STRIPE, PRESENTATION_DAY).run(NO_ARGS);

        assertThat(trips).hasSize(DemoShowcaseSeeder.ENDED_TRIPS + ACTIVE_TRIP_VEHICLES.size());
        verify(paymentMethodRepository, never()).save(any());
        verify(paymentRepository, never()).save(any());
        verify(paymentRepository, never()).saveAll(anyIterable());
    }

    @Test
    void leavesTheShowcaseAsItIsOnceBothPartsExist() {
        withoutScheduler();
        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);
        int savedTrips = trips.size();

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        assertThat(stations).hasSize(7);
        assertThat(trips).hasSize(savedTrips);
        verify(stationRepository, times(2)).saveAll(anyIterable());
    }

    @Test
    void schedulesTheActivityAgainAfterARestartBeforeLiveAt() {
        withScheduler();
        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        assertThat(stations).hasSize(7);
        verify(scheduler, times(2)).schedule(any(Runnable.class), any(Instant.class));
    }

    @Test
    void createsNothingWithoutTheDemoAccounts() {
        withScheduler();
        when(userRepository.findByEmail(DemoDataSeeder.OPERATOR_EMAIL))
                .thenReturn(Optional.empty());

        seeder(FAKE, PRESENTATION_DAY).run(NO_ARGS);

        verify(stationRepository, never()).saveAll(anyIterable());
        verify(scheduler, never()).schedule(any(Runnable.class), any(Instant.class));
    }

    private void assertActivityInProgress() {
        assertThat(trips.stream().filter(trip -> trip.getStatus() == TripStatus.ACTIVE))
                .extracting(Trip::getUsername, trip -> trip.getVehicle().getCode())
                .containsExactly(
                        tuple(DemoShowcaseSeeder.riderEmail(1), "EB-1001"),
                        tuple(DemoShowcaseSeeder.riderEmail(2), "EB-1002"),
                        tuple(DemoShowcaseSeeder.riderEmail(3), "EB-1003"),
                        tuple(DemoShowcaseSeeder.riderEmail(4), "EB-1004"),
                        tuple(DemoShowcaseSeeder.riderEmail(5), "CB-1001"));
        assertThat(bookings.stream().filter(b -> b.getStatus() == BookingStatus.IN_PROGRESS))
                .extracting(booking -> booking.getVehicle().getCode())
                .containsExactly("WB-1001", "HB-1001");

        List<MaintenanceTicket> open = tickets.stream()
                .filter(ticket -> ticket.getStatus() == TicketStatus.OPEN)
                .toList();
        assertThat(open).extracting(ticket -> ticket.getVehicle().getCode())
                .containsExactly("EB-1005", "CB-1002");
        MaintenanceTicket unassigned = open.getFirst();
        assertThat(unassigned.getTechnician()).isNull();
        assertThat(unassigned.getDeadline()).isBefore(NOW.plus(SLA_ALERT_LEAD)).isAfter(NOW);
        assertThat(open.getLast().getTechnician()).isEqualTo(operator);

        assertThat(swapTasks.stream().filter(task -> task.getStatus() == TaskStatus.OPEN))
                .extracting(task -> task.getVehicle().getCode())
                .containsExactly("AT-1001", "EB-1006", "EB-1007");
        assertThat(vehicles.get("EB-1007").getBatteryLevel()).isEqualTo(8);
        assertThat(vehicles.get("EB-1008").getStatus()).isEqualTo(VehicleStatus.REMOVED);

        Map<VehicleStatus, Long> byStatus = new HashMap<>();
        vehicles.values().forEach(v -> byStatus.merge(v.getStatus(), 1L, Long::sum));
        assertThat(byStatus).containsEntry(VehicleStatus.IN_USE, 7L)
                .containsEntry(VehicleStatus.MAINTENANCE, 5L)
                .containsEntry(VehicleStatus.REMOVED, 1L);
    }

    private Runnable scheduledTask() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).schedule(task.capture(), any(Instant.class));
        return task.getValue();
    }

    private void withScheduler() {
        when(schedulers.getIfUnique()).thenReturn(scheduler);
    }

    private void withoutScheduler() {
        when(schedulers.getIfUnique()).thenReturn(null);
    }

    private DemoShowcaseSeeder seeder(String paymentAdapter, LocalDate presentationDay) {
        if (FAKE.equals(paymentAdapter)) {
            // DemoDataSeeder gives the demo rider a card when payments are fake.
            cards.putIfAbsent(DemoDataSeeder.RIDER_EMAIL, new PaymentMethod(
                    DemoDataSeeder.RIDER_EMAIL, FakePaymentAdapter.APPROVED_CARD,
                    DemoDataSeeder.CARD_LAST4));
        }
        PricingProperties pricing = new PricingProperties(new BigDecimal("1.00"),
                new BigDecimal("0.15"), new BigDecimal("0.30"), 90);
        return new DemoShowcaseSeeder(new DemoProperties("synthetic-credential"),
                new DemoShowcaseProperties(presentationDay, LocalTime.of(11, 0),
                        LocalTime.of(12, 40), 12, LIVE_AT),
                stationRepository, vehicleRepository, userRepository, paymentMethodRepository,
                paymentRepository, supportNeedRepository, tripRepository, reservationRepository,
                bookingRepository, ticketRepository, swapTaskRepository, pricing,
                new ReservationProperties(Duration.ofMinutes(15), new BigDecimal("0.50")),
                new AccessibleBookingProperties(new BigDecimal("5.00"), ZONE,
                        Duration.ofMinutes(15)),
                new MaintenanceProperties(TICKET_SLA, Duration.ofMinutes(10), SLA_ALERT_LEAD),
                new PaymentProperties(new BigDecimal("10.00"), "eur"),
                new TripCostCalculator(pricing), passwordEncoder,
                Clock.fixed(NOW, ZoneOffset.UTC), transactionManager, schedulers,
                paymentAdapter);
    }

    private static <T> T keep(List<T> saved, T entity) {
        saved.add(entity);
        return entity;
    }

    private static <T> List<T> listOf(Iterable<T> entities) {
        return StreamSupport.stream(entities.spliterator(), false).toList();
    }
}