package pt.ua.tqs.flexmotion_cycles.config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@ExtendWith(MockitoExtension.class)
class DemoDataSeederTest {

    private static final String DEMO_CREDENTIAL = "synthetic-credential";
    private static final String CREDENTIAL_HASH = "synthetic-hash";
    private static final String FAKE = "fake";
    private static final String STRIPE = "stripe";
    private static final ApplicationArguments NO_ARGS = new DefaultApplicationArguments();
    private static final DemoProperties PROPERTIES = new DemoProperties(DEMO_CREDENTIAL);
    private static final long HUB_ID = 3L;

    @Mock
    private StationRepository stationRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PaymentMethodRepository paymentMethodRepository;

    @Mock
    private SupportNeedRepository supportNeedRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void seedsTwoConventionalStationsAtTheSimulatorPositionsAndOneAccessibleHub() {
        seeder(FAKE).run(NO_ARGS);

        assertThat(savedBy(stationRepository))
                .extracting(Station::getName, Station::getType, Station::getLatitude,
                        Station::getLongitude, Station::getDockCapacity)
                .containsExactly(
                        tuple("Vale Claro Central", StationType.CONVENTIONAL, 40.6405, -8.6538, 10),
                        tuple("Vale Claro Riverside", StationType.CONVENTIONAL, 40.6420, -8.6500,
                                10),
                        tuple("Vale Claro Accessible Hub", StationType.ACCESSIBLE, 40.6390,
                                -8.6520, 6));
    }

    @Test
    void opensTheAccessibleHubStepFreeWithATechnicianFromNineToSix() {
        seeder(FAKE).run(NO_ARGS);

        Station hub = savedBy(stationRepository).get(2);
        assertThat(hub.getStepFreeAccess()).isTrue();
        assertThat(hub.getTechnicianFrom()).isEqualTo(LocalTime.of(9, 0));
        assertThat(hub.getTechnicianTo()).isEqualTo(LocalTime.of(18, 0));
    }

    @Test
    void seedsTheSimulatedConventionalVehiclesAndOneOfEachAccessibleType() {
        seeder(FAKE).run(NO_ARGS);

        List<Station> stations = savedBy(stationRepository);
        assertThat(savedBy(vehicleRepository))
                .allSatisfy(vehicle -> {
                    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
                    assertThat(vehicle.getBatteryLevel()).isEqualTo(100);
                })
                .extracting(Vehicle::getCode, Vehicle::getType, Vehicle::getStation)
                .containsExactly(
                        tuple("EB-0001", VehicleType.E_BIKE, stations.get(0)),
                        tuple("EB-0002", VehicleType.E_BIKE, stations.get(0)),
                        tuple("CB-0001", VehicleType.CARGO_E_BIKE, stations.get(1)),
                        tuple("WB-0001", VehicleType.WHEELCHAIR_BIKE, stations.get(2)),
                        tuple("HB-0001", VehicleType.HANDBIKE, stations.get(2)),
                        tuple("AT-0001", VehicleType.ADAPTED_TRICYCLE, stations.get(2)));
    }

    @Test
    void seedsOneVerifiedAdultAccountPerRoleWithASingleHash() {
        when(passwordEncoder.encode(DEMO_CREDENTIAL)).thenReturn(CREDENTIAL_HASH);

        seeder(FAKE).run(NO_ARGS);

        assertThat(savedBy(userRepository))
                .allSatisfy(account -> {
                    assertThat(account.isEmailVerified()).isTrue();
                    assertThat(account.getPasswordHash()).isEqualTo(CREDENTIAL_HASH);
                    assertThat(account.getBirthDate()).isEqualTo(LocalDate.of(1990, 1, 1));
                })
                .extracting(User::getEmail, User::getRole)
                .containsExactly(
                        tuple("admin@demo.flexmotion.test", Role.ADMIN),
                        tuple("operator@demo.flexmotion.test", Role.OPERATOR),
                        tuple("client@demo.flexmotion.test", Role.CLIENT_MANAGER),
                        tuple("rider@demo.flexmotion.test", Role.END_USER));
        verify(passwordEncoder).encode(DEMO_CREDENTIAL);
    }

    @Test
    void givesTheRiderTheApprovedSandboxCardAsDefaultWithTheFakeAdapter() {
        seeder(FAKE).run(NO_ARGS);

        ArgumentCaptor<PaymentMethod> saved = ArgumentCaptor.forClass(PaymentMethod.class);
        verify(paymentMethodRepository).save(saved.capture());
        PaymentMethod card = saved.getValue();
        assertThat(card.getUsername()).isEqualTo("rider@demo.flexmotion.test");
        assertThat(card.getGatewayToken()).isEqualTo(FakePaymentAdapter.APPROVED_CARD);
        assertThat(card.getLast4()).isEqualTo("4242");
        assertThat(card.isDefault()).isTrue();
    }

    @Test
    void seedsNoCardButEverythingElseWithTheStripeAdapter() {
        seeder(STRIPE).run(NO_ARGS);

        verifyNoInteractions(paymentMethodRepository);
        assertThat(savedBy(stationRepository)).hasSize(3);
        assertThat(savedBy(vehicleRepository)).hasSize(6);
        assertThat(savedBy(userRepository)).hasSize(4);
    }

    @Test
    void leavesAnAlreadySeededDatabaseAsItIs() {
        when(userRepository.existsByEmail("admin@demo.flexmotion.test")).thenReturn(true);

        seeder(FAKE).run(NO_ARGS);

        verify(stationRepository, never()).saveAll(anyIterable());
        verify(vehicleRepository, never()).saveAll(anyIterable());
        verify(userRepository, never()).saveAll(anyIterable());
        verify(paymentMethodRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    @Requirement("FM-35")
    void seedsTheSyntheticSupportNeedCatalogueWhenThereIsNone() {
        seeder(FAKE).run(NO_ARGS);

        assertThat(savedBy(supportNeedRepository))
                .extracting(SupportNeed::getName, SupportNeed::getEligibleTypes)
                .containsExactly(
                        tuple("Help with the transfer from a wheelchair",
                                Set.of(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE)),
                        tuple("Rides in their own wheelchair",
                                Set.of(VehicleType.WHEELCHAIR_BIKE)),
                        tuple("Pedals with the arms only", Set.of(VehicleType.HANDBIKE)),
                        tuple("Needs extra balance to pedal",
                                Set.of(VehicleType.ADAPTED_TRICYCLE)));
    }

    @Test
    @Requirement("FM-35")
    void keepsTheSupportNeedsAlreadyDefined() {
        when(supportNeedRepository.count()).thenReturn(2L);

        seeder(FAKE).run(NO_ARGS);

        verify(supportNeedRepository, never()).saveAll(anyIterable());
    }

    /** The VM was seeded before US-17: its hub gets the demo operator as technician. */
    @Test
    @Requirement("FM-35")
    void staffsTheHubsWithoutTechniciansWithTheDemoOperatorOnASeededDatabase() {
        when(userRepository.existsByEmail("admin@demo.flexmotion.test")).thenReturn(true);
        User operator = new User("Demo Operator", "operator@demo.flexmotion.test", "hash",
                LocalDate.of(1990, 1, 1));
        operator.changeRole(Role.OPERATOR);
        when(userRepository.findByEmail("operator@demo.flexmotion.test"))
                .thenReturn(Optional.of(operator));
        Station unstaffed = hub("Vale Claro Accessible Hub");
        Station staffed = hub("Another hub");
        User marta = new User("Marta", "marta@valeclaro.test", "hash", LocalDate.of(1990, 1, 1));
        staffed.addTechnician(marta);
        when(stationRepository.findByType(StationType.ACCESSIBLE))
                .thenReturn(List.of(unstaffed, staffed));

        seeder(FAKE).run(NO_ARGS);

        assertThat(unstaffed.isStaffedBy("operator@demo.flexmotion.test")).isTrue();
        assertThat(staffed.getTechnicians()).containsExactly(marta);
        verify(stationRepository, never()).saveAll(anyIterable());
    }

    /** C6: the VM, seeded earlier, gets the second handbike at the demo hub (US-06). */
    @Test
    @Requirement("FM-24")
    void addsASecondHandbikeToTheDemoHubOnASeededDatabase() {
        when(userRepository.existsByEmail("admin@demo.flexmotion.test")).thenReturn(true);
        Station demoHub = demoHubWithId();
        when(stationRepository.findByType(StationType.ACCESSIBLE)).thenReturn(List.of(demoHub));
        when(vehicleRepository.countByStationId(HUB_ID)).thenReturn(3L);

        seeder(FAKE).run(NO_ARGS);

        ArgumentCaptor<Vehicle> saved = ArgumentCaptor.forClass(Vehicle.class);
        verify(vehicleRepository).save(saved.capture());
        assertThat(saved.getValue())
                .extracting(Vehicle::getCode, Vehicle::getType, Vehicle::getBatteryLevel,
                        Vehicle::getStation)
                .containsExactly("HB-0002", VehicleType.HANDBIKE, 100, demoHub);
    }

    /** Every restart of the VM runs the seeder: no second copy, and never past capacity. */
    @ParameterizedTest(name = "HB-0002 exists: {0}, vehicles docked: {1}")
    @CsvSource({"true, 3", "false, 6"})
    @Requirement("FM-24")
    void leavesTheHubAsItIsWhenTheSecondHandbikeExistsOrTheHubIsFull(boolean exists,
            long docked) {
        when(userRepository.existsByEmail("admin@demo.flexmotion.test")).thenReturn(true);
        when(vehicleRepository.existsByCode("HB-0002")).thenReturn(exists);
        if (!exists) {
            when(stationRepository.findByType(StationType.ACCESSIBLE))
                    .thenReturn(List.of(demoHubWithId()));
            when(vehicleRepository.countByStationId(HUB_ID)).thenReturn(docked);
        }

        seeder(FAKE).run(NO_ARGS);

        verify(vehicleRepository, never()).save(any());
    }

    private static Station demoHubWithId() {
        Station demoHub = hub("Vale Claro Accessible Hub");
        ReflectionTestUtils.setField(demoHub, "id", HUB_ID);
        return demoHub;
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.639, -8.652), 6, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    private DemoDataSeeder seeder(String paymentAdapter) {
        return new DemoDataSeeder(PROPERTIES, stationRepository, vehicleRepository,
                userRepository, paymentMethodRepository, supportNeedRepository, passwordEncoder,
                paymentAdapter);
    }

    private static <T> List<T> savedBy(JpaRepository<T, Long> repository) {
        ArgumentCaptor<Iterable<T>> saved = ArgumentCaptor.captor();
        verify(repository).saveAll(saved.capture());
        return StreamSupport.stream(saved.getValue().spliterator(), false).toList();
    }
}
