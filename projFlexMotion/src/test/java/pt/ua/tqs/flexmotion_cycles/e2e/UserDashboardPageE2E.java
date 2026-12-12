package pt.ua.tqs.flexmotion_cycles.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.util.List;
import java.util.Set;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import com.deque.html.axecore.playwright.AxeBuilder;
import com.deque.html.axecore.results.AxeResults;
import com.deque.html.axecore.results.Rule;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.AccessToken;
import pt.ua.tqs.flexmotion_cycles.services.AccessibleBookingService;
import pt.ua.tqs.flexmotion_cycles.services.PassengerDetails;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;
import pt.ua.tqs.flexmotion_cycles.services.VehicleService;

/**
 * US-06 (FM-24) in a real browser, scenario C6: Sofia removes the handbike Helena booked, and
 * until notifications exist Helena sees on her dashboard that the booking moved to the other
 * handbike, or was cancelled and refunded; the dashboard passes the automated WCAG 2.1 AA
 * checks (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class UserDashboardPageE2E {

    private static final String HELENA = "helena@valeclaro.test";
    private static final String REMOVED = "HB-04";
    private static final String REPLACEMENT = "HB-02";
    private static final List<String> WCAG_21_AA =
            List.of("wcag2a", "wcag2aa", "wcag21a", "wcag21aa");
    /** The layout loads GSAP from a CDN; the tests never call public services. */
    private static final String CDN = "https://cdn.jsdelivr.net/**";
    /** Where the web UI keeps the session after logging in (static/js/core/auth.js). */
    private static final String SESSION_KEY = "fm.session";
    /** The table's caption (static/js/pages/dashboard.js) is its accessible name. */
    private static final String BOOKINGS_TABLE = "Your accessible bookings, latest first";

    private static Playwright playwright;
    private static Browser browser;

    private final AccessibleBookingService bookingService;
    private final VehicleService vehicleService;
    private final PaymentMethodService paymentMethodService;
    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final FakePaymentAdapter payments;
    private final TokenService tokenService;
    private final Clock clock;
    private final int port;
    private final TestAccounts accounts;

    private BrowserContext context;
    private Page page;
    private Station marginal;
    private Long removedId;
    private PassengerDetails passenger;

    @Autowired
    UserDashboardPageE2E(AccessibleBookingService bookingService, VehicleService vehicleService,
            PaymentMethodService paymentMethodService,
            AccessibleBookingRepository bookingRepository, PaymentRepository paymentRepository,
            PaymentMethodRepository paymentMethodRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository, FakePaymentAdapter payments,
            UserRepository userRepository, TokenService tokenService, Clock clock,
            @Value("${local.server.port}") int port) {
        this.bookingService = bookingService;
        this.vehicleService = vehicleService;
        this.paymentMethodService = paymentMethodService;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.payments = payments;
        this.tokenService = tokenService;
        this.clock = clock;
        this.port = port;
        this.accounts = new TestAccounts(userRepository, tokenService);
    }

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        if (playwright != null) {
            playwright.close();
        }
    }

    /** The database is shared with other ITs: start clean, children first. */
    @BeforeEach
    void setUp() {
        cleanUp();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        marginal = stationRepository.save(Station.accessible("Marginal",
                new GeoPoint(40.64, -8.65), 4, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        removedId = vehicleRepository.save(
                new Vehicle(REMOVED, VehicleType.HANDBIKE, 95, marginal)).getId();
        Long needId =
                TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE).getId();
        passenger = new PassengerDetails(TestPassengers.PASSENGER_NAME, true, Set.of(needId),
                null);
        accounts.endUser(HELENA);
        paymentMethodService.link(HELENA, FakePaymentAdapter.APPROVED_CARD);

        context = browser.newContext(new Browser.NewContextOptions()
                .setBaseURL("http://localhost:" + port)
                .setReducedMotion(ReducedMotion.REDUCE));
        context.route(CDN, Route::abort);
        page = context.newPage();
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
        cleanUp();
    }

    /** C6: the booking moves to the other handbike at the hub (BR23). */
    @Test
    @Requirement("FM-24")
    void helenaSeesHerBookingMovedToTheOtherHandbikeOnAnAccessibleDashboard() {
        vehicleRepository.save(new Vehicle(REPLACEMENT, VehicleType.HANDBIKE, 90, marginal));
        helenaBooksTheHandbikeThatSofiaRemoves();

        openTheDashboardAsHelena();

        Locator booking = bookingRow(REPLACEMENT);
        assertThat(booking).containsText("Confirmed");
        assertThat(booking).containsText("Moved from HB-04: that vehicle became unavailable.");
        assertNoViolations();
    }

    /** No other handbike at the hub: the booking is cancelled and its price refunded (BR23). */
    @Test
    @Requirement("FM-24")
    void helenaSeesHerBookingCancelledAndItsPriceRefunded() {
        helenaBooksTheHandbikeThatSofiaRemoves();

        openTheDashboardAsHelena();

        Locator booking = bookingRow(REMOVED);
        assertThat(booking).containsText("Cancelled on");
        assertThat(booking).containsText("no other of the same type was free.");
        assertThat(booking).containsText("€5.00 · Refunded");
    }

    private void helenaBooksTheHandbikeThatSofiaRemoves() {
        LocalDate day = LocalDate.of(LocalDate.now(clock).getYear() + 1, Month.DECEMBER, 16);
        bookingService.book(HELENA, REMOVED, marginal.getId(), day, LocalTime.of(15, 0),
                LocalTime.of(16, 30), passenger);
        vehicleService.remove(removedId);
    }

    /** Logs Helena in as the login page does, then waits for her bookings to load. */
    private void openTheDashboardAsHelena() {
        AccessToken token = tokenService.issue(accounts.endUser(HELENA));
        String session = """
                {"token":"%s","expiresAt":"%s","user":{"name":"Helena","email":"%s",\
                "role":"END_USER"}}""".formatted(token.value(), token.expiresAt(), HELENA);
        context.addInitScript(
                "window.sessionStorage.setItem('%s', '%s');".formatted(SESSION_KEY, session));
        page.navigate("/dashboard");
        assertThat(bookingsTable()).isVisible();
    }

    private Locator bookingsTable() {
        return page.getByRole(AriaRole.TABLE,
                new Page.GetByRoleOptions().setName(BOOKINGS_TABLE).setExact(true));
    }

    private Locator bookingRow(String code) {
        return bookingsTable().getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText(code + " · Handbike"));
    }

    private void assertNoViolations() {
        AxeResults results = new AxeBuilder(page).withTags(WCAG_21_AA).analyze();
        Assertions.assertThat(results.getViolations())
                .as("axe WCAG 2.1 AA violations on the dashboard")
                .extracting(Rule::getId)
                .isEmpty();
    }

    private void cleanUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
        paymentMethodRepository.deleteAll();
        payments.reset();
    }
}
