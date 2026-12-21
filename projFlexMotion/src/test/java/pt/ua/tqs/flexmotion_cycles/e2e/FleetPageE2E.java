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
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-03 (FM-21) and US-04 (FM-22) in a real browser: Sofia registers a station and a vehicle,
 * takes a vehicle out of service and back and removes it, and the page passes the automated
 * WCAG 2.1 AA checks (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class FleetPageE2E extends PageE2ESupport {

    private static final String SOFIA = "sofia.fleet@valeclaro.test";
    private static final String CODE = "EB-07";
    /** The table's caption (static/js/pages/fleet.js) is its accessible name. */
    private static final String VEHICLES_TABLE = "Vehicles by code, with what can be done to each";

    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    FleetPageE2E(VehicleRepository vehicleRepository, StationRepository stationRepository,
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

    @Test
    @Requirement("FM-21")
    void sofiaRegistersAStationAndAVehicleThere() {
        openAsSofia();
        assertThat(page.getByText("No vehicles are registered yet.")).isVisible();

        page.getByLabel("Name").fill("Riverside");
        page.getByLabel("Latitude").fill("40.6412");
        page.getByLabel("Longitude").fill("-8.6531");
        page.getByLabel("Docks").fill("5");
        button("Register station").click();
        assertThat(page.getByLabel("Station", new Page.GetByLabelOptions().setExact(true)))
                .containsText("Riverside");
        page.getByLabel("Code").fill(CODE);
        button("Register vehicle").click();

        Locator vehicle = vehicleRow();
        assertThat(vehicle).containsText("Available");
        assertThat(vehicle).containsText("Riverside");
        assertNoViolations("fleet");
    }

    /** US-04: AVAILABLE → MAINTENANCE → AVAILABLE → REMOVED, which is final. */
    @Test
    @Requirement("FM-22")
    void sofiaTakesAVehicleOutOfServiceBackAndRemovesIt() {
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicleRepository.save(new Vehicle(CODE, VehicleType.E_BIKE, 80, central));
        openAsSofia();

        rowButton("Take out of service").click();
        assertThat(vehicleRow()).containsText("Maintenance");
        rowButton("Put back in service").click();
        assertThat(vehicleRow()).containsText("Available");
        rowButton("Remove").click();
        button("Remove vehicle").click();

        assertThat(vehicleRow()).containsText("Removed");
        assertThat(vehicleRow().getByRole(AriaRole.BUTTON)).hasCount(0);
        Assertions.assertThat(vehicleRepository.findByCode(CODE).orElseThrow().getState())
                .isEqualTo(VehicleState.REMOVED);
    }

    private void openAsSofia() {
        User sofia = accounts.withRole(SOFIA, Role.OPERATOR);
        openAs(port, sofia, tokenService.issue(sofia), "/fleet");
    }

    private Locator button(String name) {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private Locator rowButton(String action) {
        return vehicleRow().getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(action + ": " + CODE).setExact(true));
    }

    private Locator vehicleRow() {
        return page.getByRole(AriaRole.TABLE,
                        new Page.GetByRoleOptions().setName(VEHICLES_TABLE).setExact(true))
                .getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(CODE));
    }
}