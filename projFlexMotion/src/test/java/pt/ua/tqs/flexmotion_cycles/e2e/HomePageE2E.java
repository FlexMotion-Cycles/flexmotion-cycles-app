package pt.ua.tqs.flexmotion_cycles.e2e;

import java.util.List;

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
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * The home page in a real browser: Inês sees live numbers of the fleet counted as Find an
 * e-bike counts them (US-09, FM-27), the main menu shows each visitor only the pages of their
 * role (US-02, FM-20), and the page passes the automated WCAG 2.1 AA checks (axe).
 * Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class HomePageE2E extends PageE2ESupport {

    private static final String INES = "ines.home@valeclaro.test";
    private static final String SOFIA = "sofia.home@valeclaro.test";
    /** The card's heading (templates/home.html) is its accessible name. */
    private static final String LIVE_CARD = "Right now in Vale Claro";
    private static final List<String> RIDER_PAGES =
            List.of("Find an e-bike", "Accessible vehicles", "My dashboard", "Payments");
    private static final List<String> OPERATOR_PAGES =
            List.of("Operations", "Hub agenda", "Maintenance", "Fleet");
    private static final List<String> OTHER_STAFF_PAGES = List.of("Back office", "Admin");

    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    HomePageE2E(VehicleRepository vehicleRepository, StationRepository stationRepository,
            UserRepository userRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
    }

    /** The database is shared with other ITs: start and end clean, children first. */
    @BeforeEach
    @AfterEach
    void cleanUp() {
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
    }

    /** Only e-bikes with at least 20% battery are ready to ride: 19% is not counted. */
    @Test
    @Requirement("FM-27")
    void inesSeesTheLiveNumbersOfTheFleet() {
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        Station riverside = stationRepository.save(
                new Station("Riverside", 40.6412, -8.6531, 5, StationType.CONVENTIONAL));
        vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80, central));
        vehicleRepository.save(new Vehicle("EB-02", VehicleType.E_BIKE, 19, central));
        vehicleRepository.save(new Vehicle("EB-03", VehicleType.E_BIKE, 20, riverside));
        User ines = accounts.endUser(INES);

        openAs(port, ines, tokenService.issue(ines), "/");

        Locator live = page.getByRole(AriaRole.COMPLEMENTARY,
                new Page.GetByRoleOptions().setName(LIVE_CARD));
        assertThat(live).hasAttribute("aria-busy", "false");
        assertThat(stat(live, "E-bikes ready to ride")).hasText("2");
        assertThat(stat(live, "Stations")).hasText("2");
        assertThat(stat(live, "Free docks")).hasText("12");
    }

    /** A visitor is offered the rider pages and the login; the staff pages stay hidden. */
    @Test
    @Requirement("FM-20")
    void aVisitorSeesTheRiderPagesAndTheLogin() {
        openAnonymously(port, "/");
        assertNoViolations("home");

        RIDER_PAGES.forEach(name -> assertThat(menuLink(name)).isVisible());
        OPERATOR_PAGES.forEach(name -> assertThat(menuLink(name)).isHidden());
        OTHER_STAFF_PAGES.forEach(name -> assertThat(menuLink(name)).isHidden());
        assertThat(menuLink("Log in")).hasAttribute("href", "/login?next=%2F");
    }

    /** US-02: an operator sees the operator pages only, not the rider, client or admin ones. */
    @Test
    @Requirement("FM-20")
    void sofiaSeesOnlyTheOperatorPages() {
        User sofia = accounts.withRole(SOFIA, Role.OPERATOR);

        openAs(port, sofia, tokenService.issue(sofia), "/");

        OPERATOR_PAGES.forEach(name -> assertThat(menuLink(name)).isVisible());
        RIDER_PAGES.forEach(name -> assertThat(menuLink(name)).isHidden());
        OTHER_STAFF_PAGES.forEach(name -> assertThat(menuLink(name)).isHidden());
        assertThat(menuLink("Log in")).isHidden();
        assertThat(page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Log out"))).isVisible();
    }

    /** The value shown under a term of the live card. */
    private Locator stat(Locator live, String term) {
        return live.locator(".home-live__stat")
                .filter(new Locator.FilterOptions().setHasText(term))
                .getByRole(AriaRole.DEFINITION);
    }

    /** Includes hidden links, so a hidden page is found and checked, not just missing. */
    private Locator menuLink(String name) {
        return page.getByRole(AriaRole.NAVIGATION,
                        new Page.GetByRoleOptions().setName("Main"))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions()
                        .setName(name).setExact(true).setIncludeHidden(true));
    }
}
