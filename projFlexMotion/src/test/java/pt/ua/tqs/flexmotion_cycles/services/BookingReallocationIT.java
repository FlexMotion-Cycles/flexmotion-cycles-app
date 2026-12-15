package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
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
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/**
 * BR23 against real transactions: the reallocation runs in the transaction that takes the
 * vehicle out of service, and the refund only after that transaction commits.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BookingReallocationIT {

    private static final String INES = TestAccounts.INES;
    private static final String RUI = "rui@valeclaro.test";
    private static final String CODE = "HB-04";
    private static final String REPLACEMENT = "HB-02";
    /** Bookings start in the future and the test runs with the real clock. */
    private static final int DAYS_AHEAD = 7;

    private final AccessibleBookingService bookingService;
    private final VehicleService vehicleService;
    private final PaymentMethodService paymentMethodService;
    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final FakePaymentAdapter payments;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final TransactionTemplate concurrentTransaction;
    private final TestAccounts accounts;

    private Station marginal;
    private Long handbikeId;
    private PassengerDetails passenger;

    @Autowired
    BookingReallocationIT(AccessibleBookingService bookingService, VehicleService vehicleService,
            PaymentMethodService paymentMethodService,
            AccessibleBookingRepository bookingRepository, PaymentRepository paymentRepository,
            PaymentMethodRepository paymentMethodRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository, FakePaymentAdapter payments, Clock clock,
            PlatformTransactionManager transactionManager, UserRepository userRepository,
            TokenService tokenService) {
        this.bookingService = bookingService;
        this.vehicleService = vehicleService;
        this.paymentMethodService = paymentMethodService;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.payments = payments;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        this.concurrentTransaction = new TransactionTemplate(transactionManager);
        concurrentTransaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.accounts = new TestAccounts(userRepository, tokenService);
    }

    /** The database is shared with other ITs: start clean, children first. */
    @BeforeEach
    void setUp() {
        cleanUp();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        marginal = stationRepository.save(Station.accessible("Marginal",
                new GeoPoint(40.64, -8.65), 4, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        handbikeId = vehicleRepository.save(
                new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal)).getId();
        Long needId =
                TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE).getId();
        passenger = new PassengerDetails(TestPassengers.PASSENGER_NAME, true, Set.of(needId),
                null);
        // Booking needs a verified email and a linked card (BR2).
        accounts.endUser(INES);
        accounts.endUser(RUI);
        paymentMethodService.link(INES, FakePaymentAdapter.APPROVED_CARD);
        paymentMethodService.link(RUI, FakePaymentAdapter.APPROVED_CARD);
    }

    /** Other ITs delete vehicles and stations but not accessible bookings. */
    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
        paymentMethodRepository.deleteAll();
        payments.reset();
    }

    /**
     * The reallocation runs in the transaction that takes the vehicle out of service: if that
     * transaction rolls back, the cancellation is undone and nothing is refunded.
     */
    @Test
    @Requirement("FM-24")
    void aRolledBackDeactivationKeepsTheBookingAndRefundsNothing() {
        book(INES, CODE, LocalTime.of(10, 0), LocalTime.of(11, 30));

        transaction.executeWithoutResult(status -> {
            vehicleService.deactivate(handbikeId);
            assertThat(bookingRepository.findAll()).singleElement().satisfies(booking ->
                    assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED));
            status.setRollbackOnly();
        });

        assertThat(bookingRepository.findAll()).singleElement().satisfies(booking ->
                assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED));
        assertThat(vehicleRepository.findById(handbikeId).orElseThrow().getState())
                .isEqualTo(VehicleState.AVAILABLE);
        assertThat(payments.refundedCharges()).isEmpty();
    }

    /**
     * The removal moves Ines's booking to HB-02 and locks it, and commits first, so Rui's
     * concurrent booking of HB-02 for an overlapping window fails and is refunded: HB-02 never
     * holds two overlapping bookings (BR21).
     */
    @Test
    @Requirement("FM-24")
    void aConcurrentBookingOfTheReplacementLosesToTheReallocation() {
        vehicleRepository.save(new Vehicle(REPLACEMENT, VehicleType.HANDBIKE, 95, marginal));
        book(INES, CODE, LocalTime.of(10, 0), LocalTime.of(11, 30));

        assertThatThrownBy(() -> transaction.executeWithoutResult(first -> {
            book(RUI, REPLACEMENT, LocalTime.of(11, 0), LocalTime.of(12, 30));
            concurrentTransaction.executeWithoutResult(
                    second -> vehicleService.remove(handbikeId));
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(confirmedBookingsOf(REPLACEMENT)).extracting(AccessibleBooking::getUsername)
                .containsExactly(INES);
        assertThat(payments.refundedCharges()).hasSize(1);
    }

    /**
     * The removal commits first, so a concurrent booking of the removed vehicle fails and is
     * refunded: no booking is left on a vehicle that was removed without reallocating it.
     */
    @Test
    @Requirement("FM-24")
    void aConcurrentBookingOfTheRemovedVehicleLosesToTheRemoval() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(first -> {
            book(RUI, CODE, LocalTime.of(10, 0), LocalTime.of(11, 30));
            concurrentTransaction.executeWithoutResult(
                    second -> vehicleService.remove(handbikeId));
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(bookingRepository.findAll()).isEmpty();
        assertThat(vehicleRepository.findById(handbikeId).orElseThrow().getState())
                .isEqualTo(VehicleState.REMOVED);
        assertThat(payments.refundedCharges()).hasSize(1);
    }

    private void book(String username, String code, LocalTime start, LocalTime end) {
        bookingService.book(username, code, marginal.getId(),
                LocalDate.now(clock).plusDays(DAYS_AHEAD), start, end, passenger);
    }

    private List<AccessibleBooking> confirmedBookingsOf(String code) {
        return bookingRepository.findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(
                vehicleRepository.findByCode(code).orElseThrow(), BookingStatus.CONFIRMED,
                clock.instant());
    }
}
