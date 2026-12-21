package pt.ua.tqs.flexmotion_cycles.config;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/**
 * Synthetic data for the k6 load tests (FM-793), created at start-up in the "loadtest"
 * profile only. Pool slot n is rider n and e-bike n: the rider is an adult with a verified
 * email and a default sandbox card (BR1, BR2); the e-bike is AVAILABLE and fully charged at
 * a conventional station (BR4). Seeds once: if the first rider exists, nothing is created.
 */
@Component
@Profile(LoadTestProperties.PROFILE)
public class LoadTestDataSeeder implements ApplicationRunner {

    static final String STATION_NAME_FORMAT = "LT Station %02d";
    static final String VEHICLE_CODE_FORMAT = "LT-%04d";
    static final String RIDER_EMAIL_FORMAT = "rider-%04d@loadtest.flexmotion.test";
    static final String RIDER_NAME_FORMAT = "Load Test Rider %04d";
    static final String CLIENT_MANAGER_EMAIL = "client-manager@loadtest.flexmotion.test";
    static final String CLIENT_MANAGER_NAME = "Load Test Client Manager";

    static final LocalDate RIDER_BIRTH_DATE = LocalDate.of(1990, 1, 1);
    static final int FULL_BATTERY = 100;
    static final int CARGO_EVERY = 10;
    static final String CARD_LAST4 = "4242";

    private static final String FAKE_PAYMENT_ADAPTER = "fake";
    private static final double OVERFLOW_RADIUS_METERS = 10.0;
    private static final double FIRST_LATITUDE = 40.6300;
    private static final double FIRST_LONGITUDE = -8.6650;
    private static final double GRID_STEP_DEGREES = 0.005;
    private static final int GRID_COLUMNS = 5;

    private static final Logger log = LoggerFactory.getLogger(LoadTestDataSeeder.class);

    private final LoadTestProperties properties;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final PasswordEncoder passwordEncoder;
    private final String paymentAdapter;

    public LoadTestDataSeeder(LoadTestProperties properties, StationRepository stationRepository,
            VehicleRepository vehicleRepository, UserRepository userRepository,
            PaymentMethodRepository paymentMethodRepository, PasswordEncoder passwordEncoder,
            @Value("${flexmotion.payment.adapter}") String paymentAdapter) {
        this.properties = properties;
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.passwordEncoder = passwordEncoder;
        this.paymentAdapter = paymentAdapter;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        requireFakePayments();
        requireADockForEveryVehicle();
        if (userRepository.existsByEmail(riderEmail(1))) {
            log.info("Load test data already present; nothing seeded");
            return;
        }
        List<Station> stations = stations();
        stationRepository.saveAll(stations);
        vehicleRepository.saveAll(vehicles(stations));
        String passwordHash = passwordEncoder.encode(properties.password());
        userRepository.saveAll(riders(passwordHash));
        userRepository.save(clientManager(passwordHash));
        paymentMethodRepository.saveAll(cards());
        log.info("Seeded {} stations and {} riders with one e-bike each for the load tests",
                properties.stations(), properties.riders());
    }

    static String riderEmail(int slot) {
        return RIDER_EMAIL_FORMAT.formatted(slot);
    }

    private void requireFakePayments() {
        if (!FAKE_PAYMENT_ADAPTER.equals(paymentAdapter)) {
            throw new IllegalStateException(
                    "The loadtest profile needs the fake payment adapter (PAYMENT_ADAPTER=fake)");
        }
    }

    private void requireADockForEveryVehicle() {
        int docks = properties.stations() * properties.dockCapacity();
        if (properties.riders() > docks) {
            throw new IllegalStateException("Cannot dock " + properties.riders()
                    + " vehicles in " + docks + " docks; add stations or docks");
        }
    }

    private List<Station> stations() {
        return IntStream.range(0, properties.stations())
                .mapToObj(index -> Station.conventional(
                        STATION_NAME_FORMAT.formatted(index + 1), stationLocation(index),
                        properties.dockCapacity(), OVERFLOW_RADIUS_METERS))
                .toList();
    }

    private static GeoPoint stationLocation(int index) {
        int row = index / GRID_COLUMNS;
        int column = index % GRID_COLUMNS;
        return new GeoPoint(FIRST_LATITUDE + row * GRID_STEP_DEGREES,
                FIRST_LONGITUDE + column * GRID_STEP_DEGREES);
    }

    private List<Vehicle> vehicles(List<Station> stations) {
        return IntStream.rangeClosed(1, properties.riders())
                .mapToObj(slot -> new Vehicle(VEHICLE_CODE_FORMAT.formatted(slot),
                        slot % CARGO_EVERY == 0 ? VehicleType.CARGO_E_BIKE : VehicleType.E_BIKE,
                        FULL_BATTERY, stations.get((slot - 1) % stations.size())))
                .toList();
    }

    private List<User> riders(String passwordHash) {
        return IntStream.rangeClosed(1, properties.riders())
                .mapToObj(slot -> {
                    User rider = new User(RIDER_NAME_FORMAT.formatted(slot), riderEmail(slot),
                            passwordHash, RIDER_BIRTH_DATE);
                    rider.confirmEmail();
                    return rider;
                })
                .toList();
    }

    private static User clientManager(String passwordHash) {
        User clientManager = new User(CLIENT_MANAGER_NAME, CLIENT_MANAGER_EMAIL, passwordHash,
                RIDER_BIRTH_DATE);
        clientManager.confirmEmail();
        clientManager.changeRole(Role.CLIENT_MANAGER);
        return clientManager;
    }

    private List<PaymentMethod> cards() {
        return IntStream.rangeClosed(1, properties.riders())
                .mapToObj(slot -> {
                    PaymentMethod card = new PaymentMethod(riderEmail(slot),
                            FakePaymentAdapter.APPROVED_CARD, CARD_LAST4);
                    card.makeDefault();
                    return card;
                })
                .toList();
    }
}
