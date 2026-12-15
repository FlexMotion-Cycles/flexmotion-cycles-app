package pt.ua.tqs.flexmotion_cycles.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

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
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.AccessToken;
import pt.ua.tqs.flexmotion_cycles.services.PaymentMethodService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-16 (FM-34) in a real browser: the accessible booking page passes the automated WCAG 2.1 AA
 * checks (axe) and Rui books a handbike with the keyboard only. Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class AccessibleBookingPageE2E {

    private static final String RUI = "rui@valeclaro.test";
    private static final String CODE = "HB-01";
    private static final String OTHER_CODE = "WB-01";
    private static final List<String> WCAG_21_AA =
            List.of("wcag2a", "wcag2aa", "wcag21a", "wcag21aa");
    /** The layout loads GSAP from a CDN; the tests never call public services. */
    private static final String CDN = "https://cdn.jsdelivr.net/**";
    /** Where the web UI keeps the session after logging in (static/js/core/auth.js). */
    private static final String SESSION_KEY = "fm.session";
    /** Upper bound of Tab presses to reach an element, so a focus trap fails the test. */
    private static final int MAX_TABS = 40;
    /** Typed in the date field as a keyboard user does; day and month are equal (setUp). */
    private static final DateTimeFormatter TYPED_DATE = DateTimeFormatter.ofPattern("ddMMyyyy");
    /** Chromium shows time fields with AM/PM whatever the locale, so the period is typed too. */
    private static final DateTimeFormatter TYPED_TIME =
            DateTimeFormatter.ofPattern("hhmma", Locale.ENGLISH);
    private static final LocalTime START = LocalTime.of(10, 0);
    private static final LocalTime END = LocalTime.of(11, 30);
    private static final String HELENA = "helena@valeclaro.test";
    private static final String HANDBIKE_NEED = "Test support need for HANDBIKE";
    private static final String WHEELCHAIR_BIKE_NEED = "Test support need for WHEELCHAIR_BIKE";
    private static final String NOTE = "Little strength in his left arm";

    private static Playwright playwright;
    private static Browser browser;

    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final PaymentMethodService paymentMethodService;
    private final FakePaymentAdapter payments;
    private final TokenService tokenService;
    private final Clock clock;
    private final int port;
    private final TestAccounts accounts;

    private BrowserContext context;
    private Page page;
    private LocalDate day;

    @Autowired
    AccessibleBookingPageE2E(AccessibleBookingRepository bookingRepository,
            PaymentRepository paymentRepository, PaymentMethodRepository paymentMethodRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            SupportNeedRepository supportNeedRepository,
            PaymentMethodService paymentMethodService, FakePaymentAdapter payments,
            UserRepository userRepository, TokenService tokenService, Clock clock,
            @Value("${local.server.port}") int port) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.paymentMethodService = paymentMethodService;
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
        Station marginal = stationRepository.save(hub("Marginal"));
        stationRepository.save(hub("City Park"));
        vehicleRepository.save(new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal));
        vehicleRepository.save(new Vehicle(OTHER_CODE, VehicleType.WHEELCHAIR_BIKE, 90, marginal));
        // US-17: each vehicle type has a support need that gives access to it.
        TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE);
        TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.WHEELCHAIR_BIKE);
        accounts.endUser(RUI);
        paymentMethodService.link(RUI, FakePaymentAdapter.APPROVED_CARD);
        // Same day and month, so the date reads the same in any field order; always ahead.
        day = LocalDate.of(LocalDate.now(clock).getYear() + 1, Month.DECEMBER, 12);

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

    @Test
    @Requirement("FM-34")
    void theBookingPageAndItsDialogHaveNoWcagViolations() {
        logIn(RUI, "Rui");
        openThePage();
        assertNoViolations("the page");

        bookButton(CODE).click();
        assertThat(page.getByRole(AriaRole.DIALOG)).isVisible();
        assertNoViolations("the booking dialog");
    }

    @Test
    @Requirement("FM-34")
    void ruiBooksAHandbikeWithTheKeyboardOnly() {
        logIn(RUI, "Rui");
        openThePage();

        // The radio group is one tab stop; the arrow keys move between the types.
        tabTo(page.getByLabel("All accessible vehicles", exactLabel()));
        Locator handbike = page.getByLabel("Handbike", exactLabel());
        for (int i = 0; i < VehicleType.accessibleTypes().size() && !handbike.isChecked(); i++) {
            page.keyboard().press("ArrowDown");
        }
        assertThat(handbike).isChecked();
        assertThat(bookButton(OTHER_CODE)).hasCount(0);

        Locator book = bookButton(CODE);
        tabTo(book);
        page.keyboard().press("Enter");
        assertThat(page.getByLabel("Day", exactLabel())).isFocused();
        page.keyboard().type(day.format(TYPED_DATE));
        tabTo(page.getByLabel("Start", exactLabel()));
        page.keyboard().type(START.format(TYPED_TIME));
        tabTo(page.getByLabel("End", exactLabel()));
        page.keyboard().type(END.format(TYPED_TIME));
        // US-17: Rui rides himself; his name is already there and he states a support need.
        tabTo(page.getByLabel(HANDBIKE_NEED, exactLabel()));
        page.keyboard().press("Space");
        tabTo(button("Book and pay"));
        page.keyboard().press("Enter");

        assertThat(page.getByRole(AriaRole.STATUS)).containsText(CODE + " is booked");
        assertThat(page.getByRole(AriaRole.STATUS)).containsText("€5.00");
        assertThat(button("Done")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.getByRole(AriaRole.DIALOG)).isHidden();
        assertThat(book).isFocused();
        Assertions.assertThat(bookingRepository.findAll()).singleElement().satisfies(booking -> {
            Assertions.assertThat(booking.getUsername()).isEqualTo(RUI);
            Assertions.assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        });
    }

    /** Scenario C4: Helena books for her father, naming him and his support need. */
    @Test
    @Requirement("FM-35")
    void helenaNamesThePassengerAndASupportNeedWithTheKeyboardOnly() {
        accounts.endUser(HELENA);
        paymentMethodService.link(HELENA, FakePaymentAdapter.APPROVED_CARD);
        logIn(HELENA, "Helena");
        openThePage();

        Locator book = bookButton(OTHER_CODE);
        tabTo(book);
        page.keyboard().press("Enter");
        page.keyboard().type(day.format(TYPED_DATE));
        tabTo(page.getByLabel("Start", exactLabel()));
        page.keyboard().type(START.format(TYPED_TIME));
        tabTo(page.getByLabel("End", exactLabel()));
        page.keyboard().type(END.format(TYPED_TIME));
        Locator passenger = page.getByLabel("Passenger name", exactLabel());
        tabTo(passenger);
        assertThat(passenger).hasValue("Helena");
        page.keyboard().press("ControlOrMeta+A");
        page.keyboard().type(TestPassengers.PASSENGER_NAME);
        tabTo(page.getByLabel("The passenger uses a wheelchair", exactLabel()));
        page.keyboard().press("Space");
        tabTo(page.getByLabel(WHEELCHAIR_BIKE_NEED, exactLabel()));
        page.keyboard().press("Space");
        tabTo(page.getByLabel("Notes for the technician (optional)", exactLabel()));
        page.keyboard().type(NOTE);
        tabTo(button("Book and pay"));
        page.keyboard().press("Enter");

        assertThat(page.getByRole(AriaRole.STATUS)).containsText(OTHER_CODE + " is booked");
        AccessibleBooking booking = bookingRepository.findAll().getFirst();
        Assertions.assertThat(booking.getPassengerName())
                .isEqualTo(TestPassengers.PASSENGER_NAME);
        Assertions.assertThat(booking.usesWheelchair()).isTrue();
        Assertions.assertThat(booking.getNotes()).isEqualTo(NOTE);
        Assertions.assertThat(bookingRepository.findWithPassengerById(booking.getId())
                .orElseThrow().getSupportNeeds())
                .extracting(SupportNeed::getName).containsExactly(WHEELCHAIR_BIKE_NEED);
    }

    private void cleanUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
        paymentMethodRepository.deleteAll();
        payments.reset();
    }

    /** Opens the page and waits for the types and the hubs to load. */
    private void openThePage() {
        page.navigate("/accessible");
        assertThat(page.getByLabel("Handbike", exactLabel())).isVisible();
        assertThat(bookButton(CODE)).isVisible();
    }

    private void assertNoViolations(String where) {
        AxeResults results = new AxeBuilder(page).withTags(WCAG_21_AA).analyze();
        Assertions.assertThat(results.getViolations())
                .as("axe WCAG 2.1 AA violations on %s", where)
                .extracting(Rule::getId)
                .isEmpty();
    }

    /** Presses Tab until the element has the focus, as a keyboard user would. */
    private void tabTo(Locator target) {
        for (int i = 0; i < MAX_TABS && !hasFocus(target); i++) {
            page.keyboard().press("Tab");
        }
        assertThat(target).isFocused();
    }

    private static boolean hasFocus(Locator target) {
        return Boolean.TRUE.equals(
                target.evaluate("element => element === document.activeElement"));
    }

    private Locator bookButton(String code) {
        return button("Book " + code);
    }

    private Locator button(String name) {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Page.GetByLabelOptions exactLabel() {
        return new Page.GetByLabelOptions().setExact(true);
    }

    /** Logs the user in as the login page does: the session goes to sessionStorage. */
    private void logIn(String email, String name) {
        AccessToken token = tokenService.issue(accounts.endUser(email));
        String session = """
                {"token":"%s","expiresAt":"%s","user":{"name":"%s","email":"%s",\
                "role":"END_USER"}}""".formatted(token.value(), token.expiresAt(), name, email);
        context.addInitScript(
                "window.sessionStorage.setItem('%s', '%s');".formatted(SESSION_KEY, session));
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }
}
