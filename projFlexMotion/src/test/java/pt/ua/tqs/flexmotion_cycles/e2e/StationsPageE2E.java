package pt.ua.tqs.flexmotion_cycles.e2e;

import java.time.LocalTime;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import com.microsoft.playwright.options.AriaRole;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-09 (FM-27) and US-11 (FM-29) in a real browser: Inês sees only the e-bikes she can
 * unlock (BR4, BR19) and the free docks of each station, filters by type, unlocks one and
 * reserves another, a trip without a linked card is refused (BR2), and the page passes the
 * automated WCAG 2.1 AA checks (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class StationsPageE2E extends PageE2ESupport {

    private static final String INES = "ines.stations@valeclaro.test";
    private static final String EBIKE = "EB-01";
    private static final String LOW_BATTERY = "EB-02";
    private static final String CARGO = "CG-01";
    private static final String HANDBIKE = "HB-01";
    private static final String HUB = "Marginal hub";

    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final PaymentMethodService paymentMethodService;
    private final FakePaymentAdapter payments;
    private final FakeTelemetryAdapter telemetry;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    StationsPageE2E(PaymentRepository paymentRepository,
            PaymentMethodRepository paymentMethodRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            PaymentMethodService paymentMethodService, FakePaymentAdapter payments,
            FakeTelemetryAdapter telemetry, UserRepository userRepository,
            TokenService tokenService, @Value("${local.server.port}") int port) {
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.paymentMethodService = paymentMethodService;
        this.payments = payments;
        this.telemetry = telemetry;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
    }

    /** The database is shared with other ITs: start clean, children first. */
    @BeforeEach
    void setUp() {
        cleanUp();
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        stationRepository.save(
                new Station("Riverside", 40.6412, -8.6531, 5, StationType.CONVENTIONAL));
        Station hub = stationRepository.save(Station.accessible(HUB,
                new GeoPoint(40.64, -8.65), 4, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        vehicleRepository.save(new Vehicle(EBIKE, VehicleType.E_BIKE, 20, central));
        vehicleRepository.save(new Vehicle(LOW_BATTERY, VehicleType.E_BIKE, 19, central));
        vehicleRepository.save(new Vehicle(CARGO, VehicleType.CARGO_E_BIKE, 80, central));
        vehicleRepository.save(new Vehicle(HANDBIKE, VehicleType.HANDBIKE, 90, hub));
    }

    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        paymentMethodRepository.deleteAll();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        payments.reset();
        telemetry.reset();
    }

    /** BR4: 20% battery is listed, 19% is not; BR19: accessible hubs are never listed. */
    @Test
    @Requirement("FM-27")
    void inesSeesOnlyTheEbikesSheCanUnlock() {
        openAsInes();

        assertThat(summary()).hasText("2 stations · 2 e-bikes");
        Locator central = stationCard("Central");
        assertThat(central).containsText("7 free docks");
        assertThat(central).containsText("20%");
        assertThat(ebikeButton("Unlock", EBIKE)).isVisible();
        assertThat(ebikeButton("Unlock", CARGO)).isVisible();
        assertThat(page.getByText(LOW_BATTERY)).hasCount(0);
        assertThat(stationCard("Riverside")).containsText("No e-bikes here right now.");
        assertThat(page.getByText(HUB)).hasCount(0);
        assertThat(page.getByText(HANDBIKE)).hasCount(0);
        assertNoViolations("stations");
    }

    @Test
    @Requirement("FM-27")
    void inesFiltersTheStationsByCargoEbikes() {
        openAsInes();
        assertThat(summary()).hasText("2 stations · 2 e-bikes");

        Locator cargo = page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Cargo e-bikes").setExact(true));
        cargo.click();

        assertThat(cargo).hasAttribute("aria-pressed", "true");
        assertThat(summary()).hasText("1 station · 1 cargo e-bike");
        assertThat(ebikeButton("Unlock", CARGO)).isVisible();
        assertThat(ebikeButton("Unlock", EBIKE)).isHidden();
        assertThat(stationCard("Riverside")).isHidden();
    }

    /** The unlock command reaches the e-bike; the trip waits for the lock to open (BR7). */
    @Test
    @Requirement("FM-27")
    void inesUnlocksAnEbike() {
        paymentMethodService.link(INES, FakePaymentAdapter.APPROVED_CARD);
        openAsInes();

        ebikeButton("Unlock", EBIKE).click();
        Locator dialog = dialog("Unlock " + EBIKE);
        dialogButton(dialog, "Unlock").click();

        assertThat(dialog.getByRole(AriaRole.STATUS)).hasText(
                "Unlock sent to " + EBIKE + ". Your trip starts when the lock opens.");
        Assertions.assertThat(telemetry.unlockCommands()).containsExactly(EBIKE);
        Assertions.assertThat(
                tripRepository.findByVehicleCodeAndStatus(EBIKE, TripStatus.UNLOCK_REQUESTED))
                .isPresent();
    }

    /** BR2: without a linked card the unlock is refused and no command is sent. */
    @Test
    @Requirement("FM-27")
    void anUnlockWithoutALinkedCardIsRefused() {
        openAsInes();

        ebikeButton("Unlock", EBIKE).click();
        Locator dialog = dialog("Unlock " + EBIKE);
        dialogButton(dialog, "Unlock").click();

        assertThat(dialog.getByRole(AriaRole.ALERT))
                .hasText("A linked payment method is required");
        Assertions.assertThat(telemetry.unlockCommands()).isEmpty();
    }

    /** BR5: the reserved e-bike is held for Inês and leaves the list. */
    @Test
    @Requirement("FM-29")
    void inesReservesAnEbikeThatLeavesTheList() {
        paymentMethodService.link(INES, FakePaymentAdapter.APPROVED_CARD);
        openAsInes();

        ebikeButton("Reserve", EBIKE).click();
        Locator dialog = dialog("Reserve " + EBIKE);
        dialogButton(dialog, "Reserve").click();

        assertThat(dialog.getByRole(AriaRole.STATUS)).containsText(EBIKE + " is yours until");
        assertThat(dialog.getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName("My dashboard"))).isVisible();
        dialogButton(dialog, "Done").click();
        assertThat(ebikeButton("Reserve", EBIKE)).hasCount(0);
        assertThat(summary()).hasText("2 stations · 1 e-bike");
        Assertions.assertThat(vehicleRepository.findByCode(EBIKE).orElseThrow().getState())
                .isEqualTo(VehicleState.RESERVED);
    }

    private void openAsInes() {
        User ines = accounts.endUser(INES);
        openAs(port, ines, tokenService.issue(ines), "/stations");
    }

    /** The live text next to the filters, e.g. "2 stations · 2 e-bikes". */
    private Locator summary() {
        return page.locator("[data-summary]");
    }

    private Locator stationCard(String name) {
        return page.getByRole(AriaRole.ARTICLE).filter(new Locator.FilterOptions()
                .setHas(page.getByRole(AriaRole.HEADING,
                        new Page.GetByRoleOptions().setName(name).setExact(true))));
    }

    /** Each row's buttons are named after the e-bike, e.g. "Unlock EB-01". */
    private Locator ebikeButton(String action, String code) {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName(action + " " + code).setExact(true));
    }

    private Locator dialog(String title) {
        return page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions().setName(title));
    }

    private Locator dialogButton(Locator dialog, String name) {
        return dialog.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(name).setExact(true));
    }
}
