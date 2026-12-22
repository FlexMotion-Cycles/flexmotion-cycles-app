package pt.ua.tqs.flexmotion_cycles.e2e;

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
import pt.ua.tqs.flexmotion_cycles.data.ServicePolicyRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.ServicePolicy;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-17 (FM-35), US-23 (FM-41) and US-24 (FM-42) in a real browser: Paulo reads the contract
 * indicators, sets the longest trip and a station's rules and defines a support need, and the
 * page passes the automated WCAG 2.1 AA checks (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class ClientPageE2E extends PageE2ESupport {

    private static final String PAULO = "paulo.client@valeclaro.test";
    private static final String STATION = "E2E Riverside";
    /** Other tests share the support needs: only the ones named with this prefix are removed. */
    private static final String NEED_PREFIX = "E2E ";
    private static final String NEED = NEED_PREFIX + "Needs a ramp";

    private final ServicePolicyRepository servicePolicyRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    ClientPageE2E(ServicePolicyRepository servicePolicyRepository,
            SupportNeedRepository supportNeedRepository, VehicleRepository vehicleRepository,
            StationRepository stationRepository, UserRepository userRepository,
            TokenService tokenService, @Value("${local.server.port}") int port) {
        this.servicePolicyRepository = servicePolicyRepository;
        this.supportNeedRepository = supportNeedRepository;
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
        servicePolicyRepository.deleteAll();
        supportNeedRepository.deleteAll(supportNeedRepository.findAll().stream()
                .filter(need -> need.getName().startsWith(NEED_PREFIX))
                .toList());
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
    }

    /** US-24: business and technical indicators of the chosen period. */
    @Test
    @Requirement("FM-42")
    void pauloSeesTheIndicatorsOfThePeriodHeChooses() {
        openAsPaulo();
        assertThat(page.getByText("Utilisation", new Page.GetByTextOptions().setExact(true)))
                .isVisible();

        page.getByLabel("From", new Page.GetByLabelOptions().setExact(true)).fill("2026-01-01");
        page.getByLabel("To", new Page.GetByLabelOptions().setExact(true)).fill("2026-01-31");
        button("Show indicators").click();

        assertThat(page.getByText("API requests", new Page.GetByTextOptions().setExact(true)))
                .isVisible();
        assertThat(page.getByText("Mean time to repair",
                new Page.GetByTextOptions().setExact(true))).isVisible();
        assertNoViolations("client");
    }

    /** BR18: 15 to 240 minutes, for trips started from now on. */
    @Test
    @Requirement("FM-41")
    void pauloSetsTheLongestTrip() {
        openAsPaulo();
        Locator duration = page.getByLabel("Maximum trip duration (minutes)");
        assertThat(duration).hasValue("90");

        duration.fill("120");
        button("Save duration").click();

        assertThat(page.getByText("Trips started from now on can last up to 120 minutes."))
                .isVisible();
        Assertions.assertThat(servicePolicyRepository.findAll())
                .extracting(ServicePolicy::getMaxTripMinutes)
                .containsExactly(120);
    }

    @Test
    @Requirement("FM-41")
    void pauloChangesTheDocksAndTypesOfAStation() {
        Station riverside = stationRepository.save(
                new Station(STATION, 40.6412, -8.6531, 10, StationType.CONVENTIONAL));
        openAsPaulo();
        Locator station = page.getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(STATION));

        station.getByLabel("Docks at " + STATION).fill("12");
        station.getByRole(AriaRole.CHECKBOX,
                new Locator.GetByRoleOptions().setName("Cargo e-bike")).uncheck();
        station.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Save the rules of " + STATION)).click();

        assertThat(page.getByText("Rules of " + STATION + " saved.")).isVisible();
        Station saved = stationRepository.findById(riverside.getId()).orElseThrow();
        Assertions.assertThat(saved.getDockCapacity()).isEqualTo(12);
        Assertions.assertThat(saved.getAllowedTypes()).containsExactly(VehicleType.E_BIKE);
    }

    /** US-17 (BR19): a need gives access to accessible vehicle types only. */
    @Test
    @Requirement("FM-35")
    void pauloAddsASupportNeedAndChangesItsTypes() {
        openAsPaulo();

        page.getByLabel("Name", new Page.GetByLabelOptions().setExact(true)).fill(NEED);
        page.locator("[data-need-form]").getByLabel("Handbike").check();
        button("Add need").click();
        Locator need = page.getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(NEED));
        need.getByRole(AriaRole.CHECKBOX,
                new Locator.GetByRoleOptions().setName("Adapted tricycle")).check();
        need.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName("Save the vehicle types for " + NEED)).click();

        assertThat(page.getByText("Vehicle types for " + NEED + " saved.")).isVisible();
        SupportNeed saved = supportNeedRepository.findAll().stream()
                .filter(supportNeed -> supportNeed.getName().equals(NEED))
                .findFirst().orElseThrow();
        Assertions.assertThat(saved.getEligibleTypes())
                .containsExactlyInAnyOrder(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE);
    }

    private void openAsPaulo() {
        User paulo = accounts.withRole(PAULO, Role.CLIENT_MANAGER);
        openAs(port, paulo, tokenService.issue(paulo), "/client");
    }

    private Locator button(String name) {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName(name).setExact(true));
    }
}