package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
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
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/**
 * BR21 under concurrency: the version check happens on commit, so this test manages its own
 * transactions. The loser's charge must be refunded (GatewayCompensation).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AccessibleBookingConcurrencyIT {

    private static final String INES = TestAccounts.INES;
    private static final String RUI = "rui@valeclaro.test";
    private static final String CODE = "HB-01";
    /** Bookings start in the future and the test runs with the real clock. */
    private static final int DAYS_AHEAD = 7;

    private final AccessibleBookingService bookingService;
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

    private Long hubId;
    private PassengerDetails passenger;
    private LocalDate day;

    @Autowired
    AccessibleBookingConcurrencyIT(AccessibleBookingService bookingService,
            PaymentMethodService paymentMethodService,
            AccessibleBookingRepository bookingRepository, PaymentRepository paymentRepository,
            PaymentMethodRepository paymentMethodRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository, FakePaymentAdapter payments, Clock clock,
            PlatformTransactionManager transactionManager,
            UserRepository userRepository, TokenService tokenService) {
        this.bookingService = bookingService;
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
        Station marginal = stationRepository.save(Station.accessible("Marginal",
                new GeoPoint(40.64, -8.65), 4, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        hubId = marginal.getId();
        vehicleRepository.save(new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal));
        Long needId =
                TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE).getId();
        passenger = new PassengerDetails(TestPassengers.PASSENGER_NAME, true, Set.of(needId),
                null);
        // Booking needs a verified email and a linked card (BR2).
        accounts.endUser(INES);
        accounts.endUser(RUI);
        paymentMethodService.link(INES, FakePaymentAdapter.APPROVED_CARD);
        paymentMethodService.link(RUI, FakePaymentAdapter.APPROVED_CARD);
        day = LocalDate.now(clock).plusDays(DAYS_AHEAD);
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

    @Test
    @Requirement("FM-34")
    void onlyOneOfTwoOverlappingConcurrentBookingsIsKeptAndTheOtherIsRefunded() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(first -> {
            book(INES, LocalTime.of(10, 0), LocalTime.of(11, 30));
            // Another user books an overlapping slot of the same handbike and commits first.
            concurrentTransaction.executeWithoutResult(
                    second -> book(RUI, LocalTime.of(11, 0), LocalTime.of(12, 30)));
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(bookingRepository.findAll()).singleElement()
                .satisfies(booking -> assertThat(booking.getUsername()).isEqualTo(RUI));
        assertThat(paymentRepository.findAll()).singleElement()
                .satisfies(payment ->
                        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED));
        assertThat(payments.refundedCharges()).hasSize(1);
    }

    private void book(String username, LocalTime start, LocalTime end) {
        bookingService.book(username, CODE, hubId, day, start, end, passenger);
    }
}
