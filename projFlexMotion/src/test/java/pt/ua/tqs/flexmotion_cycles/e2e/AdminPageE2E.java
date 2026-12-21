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
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.SelectOption;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-02 (FM-20) and the hub technicians of US-17 (FM-35) in a real browser: the admin gives an
 * account a staff role and staffs a hub, and the page passes the automated WCAG 2.1 AA checks
 * (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class AdminPageE2E extends PageE2ESupport {

    private static final String ADMIN = "admin.e2e@valeclaro.test";
    private static final String RUI = "rui.e2e@valeclaro.test";
    private static final String BRUNO = "bruno.e2e@valeclaro.test";
    private static final String HUB = "E2E Marginal hub";

    private final UserRepository userRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    AdminPageE2E(UserRepository userRepository, VehicleRepository vehicleRepository,
            StationRepository stationRepository, TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.userRepository = userRepository;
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

    /** US-02: the admin's own role cannot be changed; a rider can become an operator. */
    @Test
    @Requirement("FM-20")
    void adminMakesARiderAnOperator() {
        User rui = accounts.withRole(RUI, Role.END_USER);
        openAsAdmin();

        page.getByLabel("Find an account").fill("rui.e2e");
        Locator account = page.getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(RUI));
        account.getByLabel("Role of " + rui.getName(),
                        new Locator.GetByLabelOptions().setExact(true))
                .selectOption(new SelectOption().setLabel("Operator"));
        account.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Save the role of " + rui.getName()))
                .click();

        assertThat(page.getByText(rui.getName() + " is now operator.")).isVisible();
        Assertions.assertThat(userRepository.findByEmail(RUI).orElseThrow().getRole())
                .isEqualTo(Role.OPERATOR);
        page.getByLabel("Find an account").fill(ADMIN);
        assertThat(page.getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(ADMIN))).containsText("Fixed");
        assertNoViolations("admin");
    }

    /** US-17: only operators can be technicians; removing one takes their access away. */
    @Test
    @Requirement("FM-35")
    void adminAddsAndRemovesATechnicianOfAHub() {
        User bruno = accounts.withRole(BRUNO, Role.OPERATOR);
        Station hub = stationRepository.save(Station.accessible(HUB,
                new GeoPoint(40.64, -8.65), 4, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        openAsAdmin();
        Locator hubRow = page.getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(HUB));
        assertThat(hubRow).containsText("No technician yet");

        hubRow.getByLabel("Operator to add to " + HUB)
                .selectOption(new SelectOption().setValue(String.valueOf(bruno.getId())));
        hubRow.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Add the operator to " + HUB)).click();
        assertThat(page.getByText(bruno.getName() + " is now a technician of " + HUB + "."))
                .isVisible();
        Assertions.assertThat(stationRepository.findWithTechniciansById(hub.getId())
                .orElseThrow().isStaffedBy(BRUNO)).isTrue();

        hubRow.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName("Remove " + bruno.getName() + " from " + HUB)).click();

        assertThat(hubRow).containsText("No technician yet");
        Assertions.assertThat(stationRepository.findWithTechniciansById(hub.getId())
                .orElseThrow().isStaffedBy(BRUNO)).isFalse();
    }

    private void openAsAdmin() {
        User admin = accounts.withRole(ADMIN, Role.ADMIN);
        openAs(port, admin, tokenService.issue(admin), "/admin");
    }
}