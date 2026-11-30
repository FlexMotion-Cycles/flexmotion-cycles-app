package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.ReservationStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** The version check happens on commit, so this test manages its own transactions. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReservationConcurrencyIT {

    private static final String INES = TestAccounts.INES;
    private static final String RUI = "rui@valeclaro.test";

    private final ReservationService reservationService;
    private final PaymentMethodService paymentMethodService;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final ReservationRepository reservationRepository;
    private final TripRepository tripRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final TransactionTemplate transaction;
    private final TransactionTemplate concurrentTransaction;
    private final TestAccounts accounts;

    @Autowired
    ReservationConcurrencyIT(ReservationService reservationService,
            PaymentMethodService paymentMethodService,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            ReservationRepository reservationRepository, TripRepository tripRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository,
            StationRepository stationRepository, PlatformTransactionManager transactionManager,
            UserRepository userRepository, TokenService tokenService) {
        this.reservationService = reservationService;
        this.paymentMethodService = paymentMethodService;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.reservationRepository = reservationRepository;
        this.tripRepository = tripRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.concurrentTransaction = new TransactionTemplate(transactionManager);
        concurrentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.accounts = new TestAccounts(userRepository, tokenService);
    }

    /** The context and database are shared with other ITs: start clean, children first. */
    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        paymentMethodRepository.deleteAll();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        // Reserving needs a verified email and a linked card (BR2).
        accounts.endUser(INES);
        accounts.endUser(RUI);
        paymentMethodService.link(INES, FakePaymentAdapter.APPROVED_CARD);
        paymentMethodService.link(RUI, FakePaymentAdapter.APPROVED_CARD);
    }

    @Test
    @Requirement("FM-29")
    void onlyOneOfTwoConcurrentReservationsOfTheSameVehicleSucceeds() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(first -> {
            reservationService.reserve(INES, "EB-01");
            // Another user reserves the same e-bike and commits first.
            concurrentTransaction.executeWithoutResult(
                    second -> reservationService.reserve(RUI, "EB-01"));
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(reservationRepository.findAll()).singleElement()
                .satisfies(reservation -> {
                    assertThat(reservation.getUsername()).isEqualTo(RUI);
                    assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.ACTIVE);
                });
        assertThat(vehicleRepository.findByCode("EB-01").orElseThrow().getStatus())
                .isEqualTo(VehicleStatus.RESERVED);
    }
}
