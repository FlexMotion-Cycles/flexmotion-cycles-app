package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.InOrder;
import org.mockito.Mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.PricingProperties;
import pt.ua.tqs.flexmotion_cycles.config.TripProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.ports.LockClosedEvent;
import pt.ua.tqs.flexmotion_cycles.ports.LockOpenedEvent;
import pt.ua.tqs.flexmotion_cycles.ports.TelemetryPort;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailNotVerifiedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TripNotFoundException;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:15:00Z");
    private static final String USERNAME = "ines";
    private static final PricingProperties PRICING = new PricingProperties(new BigDecimal("1.00"), new BigDecimal("0.15"), new BigDecimal("0.30"), 90);
    private static final double DOCK_RADIUS_METERS = 5.0;
    private static final Instant STARTED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final Instant CLOSED_AT = Instant.parse("2026-11-22T10:01:01Z");
    private static final GeoPoint CENTRAL_DOCK = new GeoPoint(40.6405, -8.6538);
    private static final GeoPoint NEAR_CENTRAL = new GeoPoint(40.64054, -8.6538);
    private static final GeoPoint OUTSIDE_CENTRAL = new GeoPoint(40.64055, -8.6538);
    private static final BigDecimal RESERVATION_FEE = new BigDecimal("0.50");
    private static final int MAX_TRIP_MINUTES = 90;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private TelemetryPort telemetryPort;

    @Mock 
    private StationRepository stationRepository;

    @Mock
    private ReservationService reservationService;

    @Mock
    private DepositService depositService;

    @Mock
    private AccountService accountService;

    @Mock
    private TripPaymentService tripPayments;

    @Mock
    private PendingPaymentService pendingPayments;
    @Mock
    private BatterySwapTaskRepository batterySwapTaskRepository;

    @Mock
    private RulesOfUseService rulesOfUse;

    @Mock
    private ParkingFineService parkingFines;

    private TripService service;
    private Station central;

    @BeforeEach
    void setUp() {
        service = serviceWithDockRadius(DOCK_RADIUS_METERS);
        central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
    }

    @Test
    @Requirement("FM-27")
    void unlockAtMinimumBatteryRequestsTheUnlock() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 20);
        savedTripsAreReturned();

        Trip trip = service.requestUnlock(USERNAME, "EB-01");

        assertThat(trip.getStatus()).isEqualTo(TripStatus.UNLOCK_REQUESTED);
        assertThat(trip.getUsername()).isEqualTo(USERNAME);
        assertThat(trip.getRequestedAt()).isEqualTo(NOW);
        assertThat(trip.getStartedAt()).isNull();
        verify(telemetryPort).sendUnlockCommand("EB-01");
    }

    @Test
    @Requirement("FM-27")
    void vehicleStaysAvailableUntilTheLockOpens() {
        Vehicle ebike = vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        savedTripsAreReturned();

        service.requestUnlock(USERNAME, "EB-01");

        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    }

    @Test
    @Requirement("FM-27")
    void refusesVehicleBelowMinimumBattery() {
        vehicleFound("EB-04", VehicleType.E_BIKE, 19);

        assertRefused("EB-04");
    }

    @ParameterizedTest
    @EnumSource(value = VehicleStatus.class,
            names = {"RESERVED", "IN_USE", "MAINTENANCE", "REMOVED"})
    @Requirement("FM-27")
    void refusesVehicleThatIsNotAvailable(VehicleStatus status) {
        Vehicle ebike = vehicleFound("EB-05", VehicleType.E_BIKE, 80);
        ReflectionTestUtils.setField(ebike, "status", status);

        assertRefused("EB-05");
    }

    @Test
    @Requirement("FM-27")
    void refusesVehicleWithOpenTicket() {
        Vehicle ebike = vehicleFound("EB-03", VehicleType.E_BIKE, 80);
        when(maintenanceTicketRepository.existsByVehicleAndStatus(ebike, TicketStatus.OPEN))
                .thenReturn(true);

        assertRefused("EB-03");
    }

    @Test
    @Requirement("FM-27")
    void refusesAccessibleVehicle() {
        vehicleFound("WB-02", VehicleType.WHEELCHAIR_BIKE, 90);

        assertRefused("WB-02");
    }

    @Test
    @Requirement("FM-27")
    void refusesVehicleWithPendingUnlock() {
        Vehicle ebike = vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        when(tripRepository.existsByVehicleAndStatus(ebike, TripStatus.UNLOCK_REQUESTED))
                .thenReturn(true);

        assertRefused("EB-01");
    }

    @Test
    @Requirement("FM-27")
    void refusesUserWithTripInProgress() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        when(tripRepository.existsByUsernameAndStatusIn(eq(USERNAME),
                eq(Set.of(TripStatus.UNLOCK_REQUESTED, TripStatus.ACTIVE))))
                .thenReturn(true);

        assertRefused("EB-01");
    }

    @Test
    @Requirement("FM-27")
    void refusesUnknownVehicle() {
        when(vehicleRepository.findLockedByCode("XX-99")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requestUnlock(USERNAME, "XX-99"))
                .isInstanceOf(VehicleNotFoundException.class);
        verify(telemetryPort, never()).sendUnlockCommand(any());
    }

    @Test
    @Requirement("FM-27")
    void lockOpeningStartsTheTripAtTheTelemetryTime() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        Trip trip = new Trip(USERNAME, ebike, NOW);
        Instant openedAt = Instant.parse("2026-11-22T10:15:30Z");
        when(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.UNLOCK_REQUESTED))
                .thenReturn(Optional.of(trip));

        service.onLockOpened(new LockOpenedEvent("EB-01", openedAt));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ACTIVE);
        assertThat(trip.getStartedAt()).isEqualTo(openedAt);
        assertThat(trip.getStartStation()).isEqualTo(central);
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.IN_USE);
        assertThat(ebike.getStation()).isNull();
    }

    @Test
    @Requirement("FM-27")
    void lockOpeningWithoutPendingUnlockIsIgnored() {
        when(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.UNLOCK_REQUESTED))
                .thenReturn(Optional.empty());

        assertThatCode(() -> service.onLockOpened(new LockOpenedEvent("EB-01", NOW)))
                .doesNotThrowAnyException();
    }

    @Test
    @Requirement("FM-28")
    void lockClosingAtADockEndsTheTripWithItsCostAndFreesTheVehicle() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        Trip trip = activeTripOn(ebike);
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
        assertThat(trip.getEndedAt()).isEqualTo(CLOSED_AT);
        assertThat(trip.getEndStation()).isSameAs(central);
        assertThat(trip.getCost().billedMinutes()).isEqualTo(2);
        assertThat(trip.getCost().total()).isEqualByComparingTo("1.30");
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
        assertThat(ebike.getStation()).isSameAs(central);
    }

    @Test
    @Requirement("FM-41")
    void lockOpeningKeepsTheMaximumDurationInForceAtThatMoment() {
        Trip trip = new Trip(USERNAME, new Vehicle("EB-01", VehicleType.E_BIKE, 80, central), NOW);
        when(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.UNLOCK_REQUESTED))
                .thenReturn(Optional.of(trip));
        when(rulesOfUse.maxTripMinutesAt(STARTED_AT)).thenReturn(120);

        service.onLockOpened(new LockOpenedEvent("EB-01", STARTED_AT));

        assertThat(trip.getMaxTripMinutes()).isEqualTo(120);
    }

    @Test
    @Requirement("FM-41")
    void tripEndsWithOvertimeAfterItsOwnMaximumDuration() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        Trip trip = new Trip(USERNAME, ebike, STARTED_AT);
        ebike.startUse();
        trip.start(STARTED_AT, 120);
        when(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.ACTIVE))
                .thenReturn(Optional.of(trip));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", STARTED_AT.plus(Duration.ofMinutes(100)),
                CENTRAL_DOCK));

        assertThat(trip.getCost().billedMinutes()).isEqualTo(100);
        assertThat(trip.getCost().overtimeMinutes()).isZero();
        assertThat(trip.getCost().total()).isEqualByComparingTo("16.00");
    }

    @Test
    @Requirement("FM-28")
    void lockClosingWithinTheDockRadiusEndsTheTrip() {
        Trip trip = activeTripOn(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, NEAR_CENTRAL));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
    }

    @Test
    @Requirement("FM-28")
    void lockClosingExactlyAtTheDockRadiusEndsTheTrip() {
        service = serviceWithDockRadius(CENTRAL_DOCK.distanceMetersTo(NEAR_CENTRAL));
        Trip trip = activeTripOn(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, NEAR_CENTRAL));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
    }

    @Test
    @Requirement("FM-28")
    void lockClosingOutsideADockKeepsTheTripRunning() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        Trip trip = activeTripOn(ebike);
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, OUTSIDE_CENTRAL));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ACTIVE);
        assertThat(trip.getCost()).isNull();
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.IN_USE);
        assertThat(ebike.getStation()).isNull();
    }

    @Test
    @Requirement("FM-28")
    void tripEndsAtTheClosestDockWhenSeveralAreInRange() {
        service = serviceWithDockRadius(100.0);
        Station nearby = new Station("Nearby", 40.6406, -8.6538, 10, StationType.CONVENTIONAL);
        Trip trip = activeTripOn(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        conventionalStations(nearby, central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, NEAR_CENTRAL));

        assertThat(trip.getEndStation()).isSameAs(central);
    }

    @Test
    @Requirement("FM-28")
    void lockClosingWithoutAnActiveTripIsIgnored() {
        when(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.ACTIVE))
                .thenReturn(Optional.empty());

        assertThatCode(() -> service.onLockClosed(
                new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK)))
                .doesNotThrowAnyException();
        verify(stationRepository, never()).findByType(any());
    }

    @Test
    @Requirement("FM-28")
    void findTripReturnsTheUsersOwnTrip() {
        Trip trip = new Trip(USERNAME, new Vehicle("EB-01", VehicleType.E_BIKE, 80, central), NOW);
        when(tripRepository.findByIdAndUsername(7L, USERNAME)).thenReturn(Optional.of(trip));

        assertThat(service.findTrip(USERNAME, 7L)).isSameAs(trip);
    }

    @Test
    @Requirement("FM-28")
    void tripOfAnotherUserOrUnknownIsNotFound() {
        when(tripRepository.findByIdAndUsername(7L, USERNAME)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findTrip(USERNAME, 7L)).isInstanceOf(TripNotFoundException.class);
    }

    @Test
    @Requirement("FM-29")
    void unlockOfOwnReservedVehicleLinksTheTripToTheReservation() {
        Vehicle ebike = vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        ebike.setState(VehicleState.RESERVED);
        Reservation reservation = reservationOf(ebike);
        when(reservationService.fulfilForUnlock(USERNAME, ebike, NOW))
                .thenReturn(Optional.of(reservation));
        savedTripsAreReturned();

        Trip trip = service.requestUnlock(USERNAME, "EB-01");

        assertThat(trip.getReservation()).isSameAs(reservation);
        assertThat(trip.getStatus()).isEqualTo(TripStatus.UNLOCK_REQUESTED);
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.RESERVED);
        verify(telemetryPort).sendUnlockCommand("EB-01");
    }

    @Test
    @Requirement("FM-29")
    void refusesVehicleReservedByAnotherUser() {
        Vehicle ebike = vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        ebike.setState(VehicleState.RESERVED);
        when(reservationService.fulfilForUnlock(USERNAME, ebike, NOW))
                .thenThrow(new UnlockRefusedException("Vehicle EB-01 is reserved by another user"));

        assertRefused("EB-01");
    }

    @Test
    @Requirement("FM-32")
    void refusesUnlockWithoutALinkedCard() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        when(depositService.requireDefaultCard(USERNAME))
                .thenThrow(new UnlockRefusedException("No linked payment method"));

        assertRefused("EB-01");
    }

    @Test
    @Requirement("FM-29")
    void tripFromAReservationAddsItsFeeToTheCost() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        ebike.setState(VehicleState.RESERVED);
        Instant openedAt = Instant.parse("2026-11-30T07:52:00Z");
        Instant closedAt = Instant.parse("2026-11-30T08:06:20Z");
        Trip trip = new Trip(USERNAME, ebike, openedAt, reservationOf(ebike));
        ebike.startUse();
        trip.start(openedAt, MAX_TRIP_MINUTES);
        when(tripRepository.findByVehicleCodeAndStatus("EB-01", TripStatus.ACTIVE))
                .thenReturn(Optional.of(trip));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", closedAt, CENTRAL_DOCK));

        assertThat(trip.getCost().billedMinutes()).isEqualTo(15);
        assertThat(trip.getCost().reservationFee()).isEqualByComparingTo(RESERVATION_FEE);
        assertThat(trip.getCost().total()).isEqualByComparingTo("3.75");
    }

    @Test
    @Requirement("FM-32")
    void aDeclinedDepositRefusesTheUnlockBeforeTheVehicleOpens() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        savedTripsAreReturned();
        PaymentMethod card = cardLinked();
        when(depositService.authorizeDeposit(any(Trip.class), eq(card)))
                .thenThrow(new UnlockRefusedException("Deposit declined"));

        assertThatThrownBy(() -> service.requestUnlock(USERNAME, "EB-01"))
                .isInstanceOf(UnlockRefusedException.class);
        verify(telemetryPort, never()).sendUnlockCommand(any());
    }

    @Test
    @Requirement("FM-32")
    void authorizesTheDepositOnTheDefaultCardBeforeSendingTheUnlock() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        savedTripsAreReturned();
        PaymentMethod card = cardLinked();

        Trip trip = service.requestUnlock(USERNAME, "EB-01");

        InOrder order = inOrder(depositService, tripRepository, telemetryPort);
        order.verify(depositService).requireDefaultCard(USERNAME);
        order.verify(tripRepository).save(trip);
        order.verify(depositService).authorizeDeposit(trip, card);
        order.verify(telemetryPort).sendUnlockCommand("EB-01");
    }

    @Test
    @Requirement("FM-32")
    void aVehicleThatCannotBeUnlockedIsRefusedBeforeCheckingTheCard() {
        vehicleFound("EB-04", VehicleType.E_BIKE, 19);

        assertRefused("EB-04");
        verify(depositService, never()).requireDefaultCard(any());
    }

    @Test
    @Requirement("FM-19")
    void refusesUnlockWhenTheEmailIsNotVerified() {
        doThrow(new EmailNotVerifiedException())
                .when(accountService).requireVerifiedEmail(USERNAME);

        assertThatThrownBy(() -> service.requestUnlock(USERNAME, "EB-01"))
                .isInstanceOf(EmailNotVerifiedException.class);
        verify(tripRepository, never()).save(any());
        verify(depositService, never()).authorizeDeposit(any(), any());
        verify(telemetryPort, never()).sendUnlockCommand(any());
    }

    @Test
    @Requirement("FM-39")
    void refusesUnlockOfABannedAccount() {
        doThrow(new AccountBannedException()).when(accountService).requireNotBanned(USERNAME);

        assertThatThrownBy(() -> service.requestUnlock(USERNAME, "EB-01"))
                .isInstanceOf(AccountBannedException.class);
        verify(tripRepository, never()).save(any());
        verify(depositService, never()).authorizeDeposit(any(), any());
        verify(telemetryPort, never()).sendUnlockCommand(any());
    }

    @Test
    @Requirement("FM-33")
    void refusesUnlockWhileAPaymentIsPending() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        doThrow(new PendingPaymentException()).when(pendingPayments)
                .requireNoPendingPayment(USERNAME);

        assertThatThrownBy(() -> service.requestUnlock(USERNAME, "EB-01"))
                .isInstanceOf(PendingPaymentException.class);
        verify(tripRepository, never()).save(any());
        verify(depositService, never()).authorizeDeposit(any(), any());
        verify(telemetryPort, never()).sendUnlockCommand(any());
    }

    @Test
    @Requirement("FM-33")
    void checksPendingPaymentsBeforeHoldingTheDeposit() {
        vehicleFound("EB-01", VehicleType.E_BIKE, 80);
        savedTripsAreReturned();
        PaymentMethod card = cardLinked();

        Trip trip = service.requestUnlock(USERNAME, "EB-01");

        InOrder order = inOrder(pendingPayments, depositService);
        order.verify(pendingPayments).requireNoPendingPayment(USERNAME);
        order.verify(depositService).authorizeDeposit(trip, card);
    }

    private PaymentMethod cardLinked() {
        PaymentMethod card = new PaymentMethod(USERNAME, "pm_card_visa", "4242");
        when(depositService.requireDefaultCard(USERNAME)).thenReturn(card);
        return card;
    }

    @Test
    @Requirement("FM-33")
    void lockClosingAtADockChargesTheEndedTrip() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        Trip trip = activeTripOn(ebike);
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
        verify(tripPayments).chargeTrip(trip);
    }

    @Test
    @Requirement("FM-33")
    void lockClosingOutsideADockChargesNothing() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        activeTripOn(ebike);
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, OUTSIDE_CENTRAL));

        verify(tripPayments, never()).chargeTrip(any());
    }

    @Test
    @Requirement("FM-40")
    void vehicleWithAnOpenBatterySwapTaskMovesToMaintenanceWhenTheTripEnds() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 19, central);
        Trip trip = activeTripOn(ebike);
        conventionalStations(central);
        when(batterySwapTaskRepository.existsByVehicleAndStatus(ebike, TaskStatus.OPEN))
                .thenReturn(true);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.MAINTENANCE);
        assertThat(ebike.getStation()).isSameAs(central);
        verify(tripPayments).chargeTrip(trip);
    }

    @Test
    @Requirement("FM-40")
    void vehicleWithoutAnOpenBatterySwapTaskIsAvailableWhenTheTripEnds() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 20, central);
        activeTripOn(ebike);
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    }

    @Test
    @Requirement("FM-38")
    void vehicleWithAnOpenTicketMovesToMaintenanceWhenTheTripEnds() {
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
        Trip trip = activeTripOn(ebike);
        conventionalStations(central);
        when(maintenanceTicketRepository.existsByVehicleAndStatus(ebike, TicketStatus.OPEN))
                .thenReturn(true);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.MAINTENANCE);
        assertThat(ebike.getStation()).isSameAs(central);
        verify(tripPayments).chargeTrip(trip);
    }

    @Test
    @Requirement("FM-30")
    void lockClosingInTheOverflowZoneOfAFullStationEndsTheTripThere() {
        Station full = Station.conventional("Full", CENTRAL_DOCK, 20, 10.0);
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 80, full);
        Trip trip = activeTripOn(ebike);
        conventionalStations(full);
        when(vehicleRepository.countByStationAndStatusNotIn(full,
                StationAvailabilityService.NOT_DOCKED)).thenReturn(20L);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, OUTSIDE_CENTRAL));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ENDED);
        assertThat(trip.isEndedInOverflow()).isTrue();
        assertThat(trip.getEndStation()).isSameAs(full);
        assertThat(trip.getCost().total()).isEqualByComparingTo("1.30");
        assertThat(ebike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
        assertThat(ebike.getStation()).isSameAs(full);
        verify(tripPayments).chargeTrip(trip);
    }

    @Test
    @Requirement("FM-30")
    void lockClosingAtAFreeDockIsNotAnOverflowEnd() {
        Trip trip = activeTripOn(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        assertThat(trip.isEndedInOverflow()).isFalse();
    }

    @Test
    @Requirement("FM-30")
    void lockClosingOutsideEveryDockAndOverflowZoneFinesTheImproperParking() {
        Trip trip = activeTripOn(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, OUTSIDE_CENTRAL));

        assertThat(trip.getStatus()).isEqualTo(TripStatus.ACTIVE);
        verify(parkingFines).fineImproperParking(trip, CLOSED_AT);
    }

    @Test
    @Requirement("FM-30")
    void tripEndedAtADockIsNotFined() {
        activeTripOn(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        conventionalStations(central);

        service.onLockClosed(new LockClosedEvent("EB-01", CLOSED_AT, CENTRAL_DOCK));

        verify(parkingFines, never()).fineImproperParking(any(), any());
    }

    private Vehicle vehicleFound(String code, VehicleType type, int batteryLevel) {
        Vehicle vehicle = new Vehicle(code, type, batteryLevel, central);
        when(vehicleRepository.findLockedByCode(code)).thenReturn(Optional.of(vehicle));
        return vehicle;
    }

    private void savedTripsAreReturned() {
        when(tripRepository.save(any(Trip.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void assertRefused(String vehicleCode) {
        assertThatThrownBy(() -> service.requestUnlock(USERNAME, vehicleCode))
                .isInstanceOf(UnlockRefusedException.class);
        verify(tripRepository, never()).save(any());
        verify(telemetryPort, never()).sendUnlockCommand(any());
    }

    private TripService serviceWithDockRadius(double dockRadiusMeters) {
        return new TripService(vehicleRepository,
                new ConventionalVehicleEligibility(maintenanceTicketRepository, tripRepository),
                reservationService, tripRepository,
                new TripEndLocator(stationRepository, vehicleRepository,
                        new TripProperties(dockRadiusMeters)),
                telemetryPort, new TripCostCalculator(PRICING),
                Clock.fixed(NOW, ZoneOffset.UTC), depositService, accountService,
                tripPayments, pendingPayments, rulesOfUse, batterySwapTaskRepository,
                maintenanceTicketRepository, parkingFines);
    }

    /** Inês's reservation of the given vehicle, made five minutes before NOW. */
    private Reservation reservationOf(Vehicle ebike) {
        return new Reservation(USERNAME, ebike, NOW.minusSeconds(300), Duration.ofMinutes(15), RESERVATION_FEE);
    }

    /** A trip whose lock opened at STARTED_AT, returned as the vehicle's active trip. */
    private Trip activeTripOn(Vehicle ebike) {
        Trip trip = new Trip(USERNAME, ebike, STARTED_AT);
        ebike.startUse();
        trip.start(STARTED_AT, MAX_TRIP_MINUTES);
        when(tripRepository.findByVehicleCodeAndStatus(ebike.getCode(), TripStatus.ACTIVE)).thenReturn(Optional.of(trip));
        return trip;
    }

    private void conventionalStations(Station... stations) {
        when(stationRepository.findByType(StationType.CONVENTIONAL)).thenReturn(List.of(stations));
    }
}
