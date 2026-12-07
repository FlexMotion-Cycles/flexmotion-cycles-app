package pt.ua.tqs.flexmotion_cycles.config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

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

@Component
@Profile(DemoProperties.PROFILE)
public class DemoDataSeeder implements ApplicationRunner {

    static final String ADMIN_EMAIL = "admin@demo.flexmotion.test";
    static final String OPERATOR_EMAIL = "operator@demo.flexmotion.test";
    static final String CLIENT_MANAGER_EMAIL = "client@demo.flexmotion.test";
    static final String RIDER_EMAIL = "rider@demo.flexmotion.test";

    static final LocalDate BIRTH_DATE = LocalDate.of(1990, 1, 1);
    static final int FULL_BATTERY = 100;
    static final String CARD_LAST4 = "4242";

    private static final String FAKE_PAYMENT_ADAPTER = "fake";
    private static final GeoPoint CENTRAL_LOCATION = new GeoPoint(40.6405, -8.6538);
    private static final GeoPoint RIVERSIDE_LOCATION = new GeoPoint(40.6420, -8.6500);
    private static final GeoPoint HUB_LOCATION = new GeoPoint(40.6390, -8.6520);
    private static final int CONVENTIONAL_DOCKS = 10;
    private static final int ACCESSIBLE_DOCKS = 6;
    private static final double OVERFLOW_RADIUS_METERS = 10.0;
    private static final LocalTime TECHNICIAN_FROM = LocalTime.of(9, 0);
    private static final LocalTime TECHNICIAN_TO = LocalTime.of(18, 0);

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final DemoProperties properties;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final PasswordEncoder passwordEncoder;
    private final String paymentAdapter;

    public DemoDataSeeder(DemoProperties properties, StationRepository stationRepository,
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
        if (userRepository.existsByEmail(ADMIN_EMAIL)) {
            log.info("Demo data already present; nothing seeded");
            return;
        }
        Station central = Station.conventional("Vale Claro Central", CENTRAL_LOCATION,
                CONVENTIONAL_DOCKS, OVERFLOW_RADIUS_METERS);
        Station riverside = Station.conventional("Vale Claro Riverside", RIVERSIDE_LOCATION,
                CONVENTIONAL_DOCKS, OVERFLOW_RADIUS_METERS);
        Station hub = Station.accessible("Vale Claro Accessible Hub", HUB_LOCATION,
                ACCESSIBLE_DOCKS, true, TECHNICIAN_FROM, TECHNICIAN_TO);
        stationRepository.saveAll(List.of(central, riverside, hub));
        vehicleRepository.saveAll(List.of(
                new Vehicle("EB-0001", VehicleType.E_BIKE, FULL_BATTERY, central),
                new Vehicle("EB-0002", VehicleType.E_BIKE, FULL_BATTERY, central),
                new Vehicle("CB-0001", VehicleType.CARGO_E_BIKE, FULL_BATTERY, riverside),
                new Vehicle("WB-0001", VehicleType.WHEELCHAIR_BIKE, FULL_BATTERY, hub),
                new Vehicle("HB-0001", VehicleType.HANDBIKE, FULL_BATTERY, hub),
                new Vehicle("AT-0001", VehicleType.ADAPTED_TRICYCLE, FULL_BATTERY, hub)));
        String passwordHash = passwordEncoder.encode(properties.password());
        userRepository.saveAll(List.of(
                account("Demo Admin", ADMIN_EMAIL, Role.ADMIN, passwordHash),
                account("Demo Operator", OPERATOR_EMAIL, Role.OPERATOR, passwordHash),
                account("Demo Client Manager", CLIENT_MANAGER_EMAIL, Role.CLIENT_MANAGER,
                        passwordHash),
                account("Demo Rider", RIDER_EMAIL, Role.END_USER, passwordHash)));
        if (FAKE_PAYMENT_ADAPTER.equals(paymentAdapter)) {
            PaymentMethod card = new PaymentMethod(RIDER_EMAIL, FakePaymentAdapter.APPROVED_CARD,
                    CARD_LAST4);
            card.makeDefault();
            paymentMethodRepository.save(card);
        }
        log.info("Seeded the demo stations, vehicles and one account per role");
    }

    private static User account(String name, String email, Role role, String passwordHash) {
        User user = new User(name, email, passwordHash, BIRTH_DATE);
        user.changeRole(role);
        user.confirmEmail();
        return user;
    }
}
