package pt.ua.tqs.flexmotion_cycles.e2e;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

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
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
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
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-18 (FM-36) and US-19 (FM-37) in a real browser: Bruno sees today's pick-up at his hub
 * with the battery and the support needs, hands the handbike over, records a faulty return
 * that sends it to maintenance, and marks a no-show 30 minutes after the start (BR22); a
 * technician of another hub sees none of it; the page passes the automated WCAG 2.1 AA checks
 * (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class HubPageE2E extends PageE2ESupport {

    private static final String BRUNO = "bruno.hub@valeclaro.test";
    private static final String MARTA = "marta.hub@valeclaro.test";
    private static final String HUB = "Riverside Hub";
    private static final String CODE = "HB-01";
    private static final int BATTERY = 80;
    private static final BigDecimal PRICE = new BigDecimal("5.00");
    private static final String FAULT_NOTE = "Brake cable loose";
    private static final Duration BOOKING_DURATION = Duration.ofHours(1);
    /** The agenda shows the returns due before the next day starts: end just before it. */
    private static final Duration BEFORE_MIDNIGHT = Duration.ofSeconds(1);
    /** The list's label (templates/hub.html) is its accessible name. */
    private static final String AGENDA = "Today's agenda, by time";

    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository ticketRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final AccessibleBookingProperties bookingProperties;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final Clock clock;
    private final int port;

    private Station riverside;
    private Vehicle handbike;

    @Autowired
    HubPageE2E(AccessibleBookingRepository bookingRepository,
            PaymentRepository paymentRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository ticketRepository, VehicleRepository vehicleRepository,
            StationRepository stationRepository, SupportNeedRepository supportNeedRepository,
            AccessibleBookingProperties bookingProperties, UserRepository userRepository,
            TokenService tokenService, Clock clock, @Value("${local.server.port}") int port) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.ticketRepository = ticketRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.bookingProperties = bookingProperties;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.clock = clock;
        this.port = port;
    }

    /** Bruno staffs Riverside Hub, where HB-01 is docked; Marta staffs no hub. */
    @BeforeEach
    void setUp() {
        cleanUp();
        Station hub = Station.accessible(HUB, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        hub.addTechnician(accounts.withRole(BRUNO, Role.OPERATOR));
        riverside = stationRepository.save(hub);
        handbike = vehicleRepository.save(
                new Vehicle(CODE, VehicleType.HANDBIKE, BATTERY, riverside));
    }

    /** Other ITs share the database: remove what they may leave too, children first. */
    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        TestPassengers.deleteSavedNeeds(supportNeedRepository);
        ticketRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
    }

    @Test
    @Requirement("FM-36")
    void brunoSeesTodaysPickUpWithTheBatteryAndTheSupportNeeds() {
        bookingStartingAt(now());

        openAs(BRUNO);

        Locator pickUp = entry();
        assertThat(pickUp).containsText("Pick-up");
        assertThat(pickUp).containsText("Handbike");
        assertThat(pickUp).containsText(HUB + " → " + HUB);
        assertThat(pickUp).containsText(BATTERY + "%");
        assertThat(pickUp).containsText(TestPassengers.PASSENGER_NAME + ", uses a wheelchair");
        assertThat(pickUp).containsText("Test support need for HANDBIKE");
        assertNoViolations("hub");
    }

    /** US-18: a technician sees only the bookings of the hubs they staff. */
    @Test
    @Requirement("FM-36")
    void aTechnicianOfNoHubSeesAnEmptyAgenda() {
        bookingStartingAt(now());

        openAs(MARTA);

        assertThat(page.getByText("Nothing is planned at your hubs for the rest of today."))
                .isVisible();
        assertThat(page.getByText(CODE)).hasCount(0);
    }

    /** The hand-over takes the handbike out (IN_USE); a faulty return opens a ticket. */
    @Test
    @Requirement("FM-36")
    void brunoHandsTheHandbikeOverAndRecordsAFaultyReturn() {
        bookingStartingAt(now());
        openAs(BRUNO);

        button(entry(), "Record hand-over").click();
        assertThat(page.getByText(CODE + " handed over. Have a good ride!")).isVisible();
        assertThat(entry()).containsText("Return");
        Assertions.assertThat(vehicleState()).isEqualTo(VehicleState.IN_USE);

        button(entry(), "Record return").click();
        Locator dialog = page.getByRole(AriaRole.DIALOG,
                new Page.GetByRoleOptions().setName("Return of " + CODE));
        dialog.getByLabel("Faulty: send it to maintenance").check();
        dialog.getByLabel("What did you find?").fill(FAULT_NOTE);
        button(dialog, "Record return").click();

        assertThat(page.getByText(CODE + " sent to maintenance with a ticket.")).isVisible();
        assertThat(page.getByText("Nothing is planned at your hubs for the rest of today."))
                .isVisible();
        Assertions.assertThat(vehicleState()).isEqualTo(VehicleState.MAINTENANCE);
        Assertions.assertThat(ticketRepository.findAll()).singleElement()
                .satisfies(ticket -> Assertions.assertThat(ticket.getDescription())
                        .endsWith(FAULT_NOTE));
    }

    /**
     * BR22: 30:00 after the start the passenger can be marked as no-show and the vehicle is
     * free again.
     */
    @Test
    @Requirement("FM-37")
    void brunoMarksAPassengerWhoDidNotArriveAsNoShow() {
        Long missed = bookingStartingAt(now().minus(bookingProperties.noShowWait()));
        openAs(BRUNO);
        Locator pickUp = entry();
        assertThat(pickUp).containsText("Not arrived");

        button(pickUp, "Mark no-show").click();
        Locator dialog = page.getByRole(AriaRole.DIALOG, new Page.GetByRoleOptions()
                .setName("Mark " + TestPassengers.PASSENGER_NAME + " as no-show?"));
        button(dialog, "Mark no-show").click();

        assertThat(page.getByText("Booking of " + CODE
                + " marked as no-show. The vehicle is free again.")).isVisible();
        Assertions.assertThat(bookingRepository.findById(missed).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.NO_SHOW);
        Assertions.assertThat(vehicleState()).isEqualTo(VehicleState.AVAILABLE);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MINUTES);
    }

    /** A handbike booking picked up and returned at Riverside, saved directly (synthetic). */
    private Long bookingStartingAt(Instant startsAt) {
        AccessibleBooking booking = new AccessibleBooking("rui", handbike, riverside, riverside,
                startsAt, endOnTheSameDay(startsAt), PRICE, startsAt.minus(Duration.ofDays(1)),
                TestPassengers.passengerWith(
                        TestPassengers.savedNeedFor(supportNeedRepository, VehicleType.HANDBIKE)));
        return bookingRepository.save(booking).getId();
    }

    /** One hour after the start, or just before midnight in the bookings' time zone. */
    private Instant endOnTheSameDay(Instant startsAt) {
        ZoneId zone = bookingProperties.timeZone();
        Instant lastMomentOfTheDay = LocalDate.ofInstant(startsAt, zone).plusDays(1)
                .atStartOfDay(zone).toInstant().minus(BEFORE_MIDNIGHT);
        Instant oneHourLater = startsAt.plus(BOOKING_DURATION);
        return oneHourLater.isBefore(lastMomentOfTheDay) ? oneHourLater : lastMomentOfTheDay;
    }

    private void openAs(String email) {
        User technician = accounts.withRole(email, Role.OPERATOR);
        openAs(port, technician, tokenService.issue(technician), "/hub");
    }

    /** The agenda's only entry, for HB-01. */
    private Locator entry() {
        return page.getByRole(AriaRole.LIST, new Page.GetByRoleOptions().setName(AGENDA))
                .getByRole(AriaRole.LISTITEM)
                .filter(new Locator.FilterOptions().setHasText(CODE));
    }

    private Locator button(Locator scope, String name) {
        return scope.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    private VehicleState vehicleState() {
        return vehicleRepository.findByCode(CODE).orElseThrow().getState();
    }
}
