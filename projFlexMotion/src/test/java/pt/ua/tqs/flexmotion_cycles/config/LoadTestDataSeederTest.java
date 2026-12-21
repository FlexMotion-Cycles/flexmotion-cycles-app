package pt.ua.tqs.flexmotion_cycles.config;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.anyIterable;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** Seeder of the load test data. */
@ExtendWith(MockitoExtension.class)
class LoadTestDataSeederTest {

    private static final String RIDER_CREDENTIAL = "synthetic-credential";
    private static final String CREDENTIAL_HASH = "synthetic-hash";
    private static final String FAKE = "fake";
    private static final String STRIPE = "stripe";
    private static final ApplicationArguments NO_ARGS = new DefaultApplicationArguments();
    /** 2 stations of 3 docks for 5 riders. */
    private static final LoadTestProperties SMALL_POOL =
            new LoadTestProperties(2, 3, 5, RIDER_CREDENTIAL);
    private static final String[] RIDER_EMAILS = {
            "rider-0001@loadtest.flexmotion.test", "rider-0002@loadtest.flexmotion.test",
            "rider-0003@loadtest.flexmotion.test", "rider-0004@loadtest.flexmotion.test",
            "rider-0005@loadtest.flexmotion.test"};

    @Mock
    private StationRepository stationRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PaymentMethodRepository paymentMethodRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void seedsConventionalStationsWithTheConfiguredDocks() {
        seeder(SMALL_POOL, FAKE).run(NO_ARGS);

        assertThat(savedBy(stationRepository))
                .extracting(Station::getName, Station::getType, Station::getDockCapacity,
                        Station::getOverflowRadiusMeters)
                .containsExactly(
                        tuple("LT Station 01", StationType.CONVENTIONAL, 3, 10.0),
                        tuple("LT Station 02", StationType.CONVENTIONAL, 3, 10.0));
    }

    @Test
    void seedsOneAvailableFullyChargedEbikePerRiderSpreadOverTheStations() {
        seeder(SMALL_POOL, FAKE).run(NO_ARGS);

        List<Station> stations = savedBy(stationRepository);
        assertThat(savedBy(vehicleRepository))
                .extracting(Vehicle::getCode, Vehicle::getStatus, Vehicle::getBatteryLevel,
                        Vehicle::getStation)
                .containsExactly(
                        tuple("LT-0001", VehicleStatus.AVAILABLE, 100, stations.get(0)),
                        tuple("LT-0002", VehicleStatus.AVAILABLE, 100, stations.get(1)),
                        tuple("LT-0003", VehicleStatus.AVAILABLE, 100, stations.get(0)),
                        tuple("LT-0004", VehicleStatus.AVAILABLE, 100, stations.get(1)),
                        tuple("LT-0005", VehicleStatus.AVAILABLE, 100, stations.get(0)));
    }

    @Test
    void everyTenthVehicleIsACargoEbike() {
        seeder(new LoadTestProperties(2, 10, 20, RIDER_CREDENTIAL), FAKE).run(NO_ARGS);

        assertThat(savedBy(vehicleRepository))
                .filteredOn(vehicle -> vehicle.getType() == VehicleType.CARGO_E_BIKE)
                .extracting(Vehicle::getCode)
                .containsExactly("LT-0010", "LT-0020");
    }

    @Test
    void seedsAdultRidersWithAVerifiedEmailAndASingleHash() {
        when(passwordEncoder.encode(RIDER_CREDENTIAL)).thenReturn(CREDENTIAL_HASH);

        seeder(SMALL_POOL, FAKE).run(NO_ARGS);

        assertThat(savedBy(userRepository))
                .allSatisfy(rider -> {
                    assertThat(rider.isEmailVerified()).isTrue();
                    assertThat(rider.getRole()).isEqualTo(Role.END_USER);
                    assertThat(rider.getPasswordHash()).isEqualTo(CREDENTIAL_HASH);
                    assertThat(rider.getBirthDate()).isEqualTo(LocalDate.of(1990, 1, 1));
                })
                .extracting(User::getEmail)
                .containsExactly(RIDER_EMAILS);
        verify(passwordEncoder).encode(RIDER_CREDENTIAL);
    }

    @Test
    @Requirement("FM-1559")
    void seedsAClientManagerWhoCanReadTheIndicators() {
        when(passwordEncoder.encode(RIDER_CREDENTIAL)).thenReturn(CREDENTIAL_HASH);

        seeder(SMALL_POOL, FAKE).run(NO_ARGS);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail())
                .isEqualTo("client-manager@loadtest.flexmotion.test");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.CLIENT_MANAGER);
        assertThat(saved.getValue().isEmailVerified()).isTrue();
        assertThat(saved.getValue().getPasswordHash()).isEqualTo(CREDENTIAL_HASH);
    }

    @Test
    void givesEveryRiderTheApprovedSandboxCardAsDefault() {
        seeder(SMALL_POOL, FAKE).run(NO_ARGS);

        assertThat(savedBy(paymentMethodRepository))
                .allSatisfy(card -> {
                    assertThat(card.getGatewayToken()).isEqualTo(FakePaymentAdapter.APPROVED_CARD);
                    assertThat(card.getLast4()).isEqualTo("4242");
                    assertThat(card.isDefault()).isTrue();
                })
                .extracting(PaymentMethod::getUsername)
                .containsExactly(RIDER_EMAILS);
    }

    @Test
    void leavesAnAlreadySeededDatabaseAsItIs() {
        when(userRepository.existsByEmail(RIDER_EMAILS[0])).thenReturn(true);

        seeder(SMALL_POOL, FAKE).run(NO_ARGS);

        verify(stationRepository, never()).saveAll(anyIterable());
        verify(vehicleRepository, never()).saveAll(anyIterable());
        verify(userRepository, never()).saveAll(anyIterable());
        verify(paymentMethodRepository, never()).saveAll(anyIterable());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void refusesToSeedWithoutTheFakePaymentAdapter() {
        LoadTestDataSeeder seeder = seeder(SMALL_POOL, STRIPE);

        assertThatThrownBy(() -> seeder.run(NO_ARGS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PAYMENT_ADAPTER=fake");
        verifyNoInteractions(stationRepository, vehicleRepository, userRepository,
                paymentMethodRepository);
    }

    @Test
    void seedsAsManyVehiclesAsDocks() {
        seeder(new LoadTestProperties(2, 2, 4, RIDER_CREDENTIAL), FAKE).run(NO_ARGS);

        assertThat(savedBy(vehicleRepository)).hasSize(4);
    }

    @Test
    void refusesMoreVehiclesThanDocks() {
        LoadTestDataSeeder seeder =
                seeder(new LoadTestProperties(2, 2, 5, RIDER_CREDENTIAL), FAKE);

        assertThatThrownBy(() -> seeder.run(NO_ARGS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("5 vehicles in 4 docks");
        verifyNoInteractions(stationRepository, vehicleRepository, userRepository,
                paymentMethodRepository);
    }

    private LoadTestDataSeeder seeder(LoadTestProperties properties, String paymentAdapter) {
        return new LoadTestDataSeeder(properties, stationRepository, vehicleRepository,
                userRepository, paymentMethodRepository, passwordEncoder, paymentAdapter);
    }

    /** What the seeder passed to the repository's saveAll, in order. */
    private static <T> List<T> savedBy(JpaRepository<T, Long> repository) {
        ArgumentCaptor<Iterable<T>> saved = ArgumentCaptor.captor();
        verify(repository).saveAll(saved.capture());
        return StreamSupport.stream(saved.getValue().spliterator(), false).toList();
    }
}
