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
import com.microsoft.playwright.options.SelectOption;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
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
import pt.ua.tqs.flexmotion_cycles.services.MaintenanceTicketService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-20 (FM-38) in a real browser: Sofia opens a ticket, assigns it to herself and closes it
 * after the repair, and the page passes the automated WCAG 2.1 AA checks (axe).
 * Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class MaintenancePageE2E extends PageE2ESupport {

    private static final String SOFIA = "sofia.maintenance@valeclaro.test";
    private static final String BRUNO = "bruno.maintenance@valeclaro.test";
    private static final String CODE = "EB-01";
    private static final String PROBLEM = "Flat rear tyre";
    /** The table's caption (static/js/pages/maintenance.js) is its accessible name. */
    private static final String TICKETS_TABLE = "Open maintenance tickets, due first at the top";

    private final MaintenanceTicketService ticketService;
    private final MaintenanceTicketRepository ticketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    MaintenancePageE2E(MaintenanceTicketService ticketService,
            MaintenanceTicketRepository ticketRepository, VehicleRepository vehicleRepository,
            StationRepository stationRepository, UserRepository userRepository,
            TokenService tokenService, @Value("${local.server.port}") int port) {
        this.ticketService = ticketService;
        this.ticketRepository = ticketRepository;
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
        ticketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
    }

    @Test
    @Requirement("FM-38")
    void sofiaOpensAssignsAndClosesATicket() {
        anAvailableEbike();
        User sofia = accounts.withRole(SOFIA, Role.OPERATOR);
        openAsSofia();
        assertThat(page.getByText("There are no open maintenance tickets.")).isVisible();

        page.getByLabel("Vehicle code").fill(CODE);
        page.getByLabel("What is wrong?").fill(PROBLEM);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Open ticket"))
                .click();
        Locator ticket = ticketRow();
        assertThat(ticket).containsText(PROBLEM);
        assertThat(ticket).containsText("Staff");
        assertNoViolations("maintenance");

        ticket.getByLabel("Technician for the ticket of " + CODE)
                .selectOption(new SelectOption().setValue(String.valueOf(sofia.getId())));
        ticket.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName("Assign the ticket of " + CODE)).click();
        ticketRow().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName("Close the ticket of " + CODE)).click();

        assertThat(page.getByText("There are no open maintenance tickets.")).isVisible();
        Assertions.assertThat(vehicleRepository.findByCode(CODE).orElseThrow().getState())
                .isEqualTo(VehicleState.AVAILABLE);
    }

    /** Only the assigned technician closes the ticket (US-20). */
    @Test
    @Requirement("FM-38")
    void sofiaCannotCloseATicketAssignedToBruno() {
        anAvailableEbike();
        User bruno = accounts.withRole(BRUNO, Role.OPERATOR);
        accounts.withRole(SOFIA, Role.OPERATOR);
        Long ticketId = ticketService.openByStaff(CODE, PROBLEM).getId();
        ticketService.assignTechnician(ticketId, bruno.getId());

        openAsSofia();

        Locator ticket = ticketRow();
        assertThat(ticket).containsText(PROBLEM);
        assertThat(ticket.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions()
                .setName("Close the ticket of " + CODE))).hasCount(0);
    }

    private void anAvailableEbike() {
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicleRepository.save(new Vehicle(CODE, VehicleType.E_BIKE, 80, central));
    }

    private void openAsSofia() {
        User sofia = accounts.withRole(SOFIA, Role.OPERATOR);
        openAs(port, sofia, tokenService.issue(sofia), "/maintenance");
    }

    private Locator ticketRow() {
        return page.getByRole(AriaRole.TABLE,
                        new Page.GetByRoleOptions().setName(TICKETS_TABLE).setExact(true))
                .getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(CODE));
    }
}