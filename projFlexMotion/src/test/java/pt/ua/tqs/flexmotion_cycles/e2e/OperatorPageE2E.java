package pt.ua.tqs.flexmotion_cycles.e2e;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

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
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;
import pt.ua.tqs.flexmotion_cycles.services.VehicleService;

/**
 * US-05 (FM-23) in a real browser: Sofia sees the fleet by state, the occupancy of each
 * station, battery and position from the latest telemetry, and the SLA alert of BR24; a rider
 * is refused (US-02, FM-20); the page passes the automated WCAG 2.1 AA checks (axe).
 * Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class OperatorPageE2E extends PageE2ESupport {

    private static final String SOFIA = "sofia.operator@valeclaro.test";
    private static final String BRUNO = "bruno.operator@valeclaro.test";
    private static final String INES = "ines.operator@valeclaro.test";
    private static final String EBIKE = "EB-01";
    private static final String CARGO = "CG-01";
    private static final String SPARE = "EB-02";
    private static final int LOW_BATTERY = 15;
    private static final GeoPoint LAST_POSITION = new GeoPoint(40.64051, -8.65382);
    /** The tables' captions (static/js/pages/operator.js) are their accessible names. */
    private static final String TICKETS_TABLE = "Open maintenance tickets, due first at the top";
    private static final String VEHICLES_TABLE = "Vehicles with their latest telemetry reading";

    private final MaintenanceTicketRepository ticketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final VehicleService vehicleService;
    private final MaintenanceProperties maintenanceProperties;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final Clock clock;
    private final int port;

    @Autowired
    OperatorPageE2E(MaintenanceTicketRepository ticketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            VehicleService vehicleService, MaintenanceProperties maintenanceProperties,
            UserRepository userRepository, TokenService tokenService, Clock clock,
            @Value("${local.server.port}") int port) {
        this.ticketRepository = ticketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.vehicleService = vehicleService;
        this.maintenanceProperties = maintenanceProperties;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.clock = clock;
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

    /** Available and in-maintenance vehicles take a dock; battery comes from telemetry. */
    @Test
    @Requirement("FM-23")
    void sofiaSeesTheFleetByStateAndTheOccupancyOfEachStation() {
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 2, StationType.CONVENTIONAL));
        stationRepository.save(
                new Station("Riverside", 40.6412, -8.6531, 5, StationType.CONVENTIONAL));
        Vehicle ebike = new Vehicle(EBIKE, VehicleType.E_BIKE, 80, central);
        ebike.applyTelemetry(new TelemetryReading(EBIKE, clock.instant(), LOW_BATTERY,
                LAST_POSITION, true, null));
        vehicleRepository.save(ebike);
        Long cargoId = vehicleRepository.save(
                new Vehicle(CARGO, VehicleType.CARGO_E_BIKE, 80, central)).getId();
        vehicleService.changeState(cargoId, VehicleState.MAINTENANCE);

        openAsSofia();

        assertThat(tileValue("Available")).hasText("1");
        assertThat(tileValue("Maintenance")).hasText("1");
        assertThat(tileValue("In use")).hasText("0");
        assertThat(tileValue("Low battery")).hasText("1");
        Locator centralCard = stationCard("Central");
        assertThat(centralCard).containsText("2 of 2 docks taken");
        assertThat(centralCard).containsText("1 available · 0 reserved · 1 in maintenance");
        assertThat(centralCard).containsText("Full");
        assertThat(stationCard("Riverside")).containsText("0 of 5 docks taken");
        assertThat(stationCard("Riverside")).containsText("Empty");
        Locator ebikeRow = row(VEHICLES_TABLE, EBIKE);
        assertThat(ebikeRow).containsText(LOW_BATTERY + "%");
        assertThat(ebikeRow).containsText("Low battery");
        assertThat(ebikeRow).containsText("40.64051, -8.65382");
        assertThat(row(VEHICLES_TABLE, CARGO)).containsText("No reading yet");
        assertNoViolations("operator");
    }

    /**
     * BR24: deadline - 8 h raises the alert, deadline - 8 h 01 min does not, and a ticket with
     * a technician never does.
     */
    @Test
    @Requirement("FM-23")
    void anUnassignedTicketEightHoursFromItsDeadlineRaisesTheSlaAlert() {
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        Vehicle atRisk = vehicleRepository.save(
                new Vehicle(EBIKE, VehicleType.E_BIKE, 80, central));
        Vehicle onTrack = vehicleRepository.save(
                new Vehicle(SPARE, VehicleType.E_BIKE, 80, central));
        Vehicle staffed = vehicleRepository.save(
                new Vehicle(CARGO, VehicleType.CARGO_E_BIKE, 80, central));
        Instant now = clock.instant();
        Duration alertLead = maintenanceProperties.slaAlertLead();
        ticketRepository.save(MaintenanceTicket.forStaff(atRisk, "Brake noise", now, alertLead));
        ticketRepository.save(MaintenanceTicket.forStaff(onTrack, "Loose saddle", now,
                alertLead.plusMinutes(1)));
        MaintenanceTicket assigned =
                MaintenanceTicket.forStaff(staffed, "Flat tyre", now, alertLead);
        assigned.assignTo(accounts.withRole(BRUNO, Role.OPERATOR));
        ticketRepository.save(assigned);

        openAsSofia();

        Locator alert = page.getByRole(AriaRole.ALERT)
                .filter(new Locator.FilterOptions().setHasText("8 hours or less"));
        assertThat(alert).containsText(
                "1 ticket without a technician is 8 hours or less from its deadline");
        assertThat(alert).containsText(
                "Assign a technician before the deadline: " + EBIKE + ".");
        assertThat(row(TICKETS_TABLE, EBIKE)).containsText("At risk");
        assertThat(row(TICKETS_TABLE, SPARE)).containsText("On track");
        assertThat(row(TICKETS_TABLE, CARGO)).containsText("On track");
        assertThat(row(TICKETS_TABLE, CARGO)).not().containsText("Unassigned");
    }

    /** US-02: the dashboard is for operators; a rider is told so. */
    @Test
    @Requirement("FM-20")
    void aRiderIsToldTheDashboardIsForOperators() {
        User ines = accounts.endUser(INES);

        openAs(port, ines, tokenService.issue(ines), "/operator");

        assertThat(page.getByRole(AriaRole.ALERT).filter(new Locator.FilterOptions()
                .setHasText("This page is for operators. Your account cannot see it.")))
                .isVisible();
        assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("Fleet by state"))).isHidden();
    }

    private void openAsSofia() {
        User sofia = accounts.withRole(SOFIA, Role.OPERATOR);
        openAs(port, sofia, tokenService.issue(sofia), "/operator");
    }

    /** The number on the "Fleet by state" tile with this label. */
    private Locator tileValue(String label) {
        return page.getByRole(AriaRole.REGION,
                        new Page.GetByRoleOptions().setName("Fleet by state"))
                .getByRole(AriaRole.LISTITEM)
                .filter(new Locator.FilterOptions().setHas(
                        page.getByText(label, new Page.GetByTextOptions().setExact(true))))
                .locator("[data-value]");
    }

    private Locator stationCard(String name) {
        return page.getByRole(AriaRole.REGION,
                        new Page.GetByRoleOptions().setName("Stations").setExact(true))
                .getByRole(AriaRole.LISTITEM)
                .filter(new Locator.FilterOptions().setHas(page.getByRole(AriaRole.HEADING,
                        new Page.GetByRoleOptions().setName(name).setExact(true))));
    }

    private Locator row(String caption, String code) {
        return page.getByRole(AriaRole.TABLE,
                        new Page.GetByRoleOptions().setName(caption).setExact(true))
                .getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(code));
    }
}
