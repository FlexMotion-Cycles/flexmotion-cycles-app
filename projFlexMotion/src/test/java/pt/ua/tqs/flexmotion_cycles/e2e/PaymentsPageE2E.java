package pt.ua.tqs.flexmotion_cycles.e2e;

import java.math.BigDecimal;
import java.time.Instant;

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
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * US-14 (FM-32) and US-15 (FM-33) in a real browser: Inês links a sandbox test card and pays
 * the trip the sandbox declined, and the page passes the automated WCAG 2.1 AA checks (axe).
 * Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class PaymentsPageE2E extends PageE2ESupport {

    private static final String INES = "ines.payments@valeclaro.test";
    private static final BigDecimal PENDING_AMOUNT = new BigDecimal("0.15");
    private static final Instant ENDED_AT = Instant.parse("2026-11-22T10:15:00Z");
    /** The tables' captions (static/js/pages/payments.js) are their accessible names. */
    private static final String CARDS_TABLE = "Your linked cards";
    private static final String PENDING_TABLE = "Payments you owe, oldest first";

    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final FakePaymentAdapter payments;
    private final TokenService tokenService;
    private final TestAccounts accounts;
    private final int port;

    @Autowired
    PaymentsPageE2E(PaymentRepository paymentRepository,
            PaymentMethodRepository paymentMethodRepository, TripRepository tripRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            FakePaymentAdapter payments, UserRepository userRepository,
            TokenService tokenService, @Value("${local.server.port}") int port) {
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.payments = payments;
        this.tokenService = tokenService;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.port = port;
    }

    /** The database is shared with other ITs: start and end clean, children first. */
    @BeforeEach
    @AfterEach
    void cleanUp() {
        paymentRepository.deleteAll();
        paymentMethodRepository.deleteAll();
        tripRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        payments.reset();
    }

    @Test
    @Requirement("FM-32")
    void inesLinksATestCardThatBecomesHerDefaultOne() {
        openAsInes();
        assertThat(page.getByText("You have no linked card yet.")).isVisible();

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Link card"))
                .click();

        Locator card = table(CARDS_TABLE).getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText("Card ending in 4242"));
        assertThat(card).containsText("Default");
        assertThat(page.getByText("You owe nothing.")).isVisible();
        assertNoViolations("payments");
    }

    /** BR2: a card the sandbox declines is not linked. */
    @Test
    @Requirement("FM-32")
    void aDeclinedTestCardIsNotLinked() {
        openAsInes();

        page.getByLabel("Test card").selectOption(FakePaymentAdapter.DECLINED_CARD);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Link card"))
                .click();

        assertThat(page.getByRole(AriaRole.ALERT)
                .filter(new Locator.FilterOptions().setHasText("declined the card")))
                .isVisible();
        assertThat(page.getByText("You have no linked card yet.")).isVisible();
    }

    /** BR8: once the declined trip is paid nothing is owed and trips are allowed again. */
    @Test
    @Requirement("FM-33")
    void inesPaysTheTripTheSandboxDeclined() {
        Payment pending = pendingTripPayment();
        openAsInes();
        Locator owed = table(PENDING_TABLE).getByRole(AriaRole.ROW)
                .filter(new Locator.FilterOptions().setHasText("€0.15"));
        assertThat(owed).containsText("Trip");

        owed.getByRole(AriaRole.BUTTON,
                new Locator.GetByRoleOptions().setName("Pay €0.15 for the trip")).click();

        assertThat(page.getByText("You owe nothing.")).isVisible();
        Assertions.assertThat(
                paymentRepository.findById(pending.getId()).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.CAPTURED);
    }

    private void openAsInes() {
        User ines = accounts.endUser(INES);
        openAs(port, ines, tokenService.issue(ines), "/payments");
    }

    private Locator table(String caption) {
        return page.getByRole(AriaRole.TABLE,
                new Page.GetByRoleOptions().setName(caption).setExact(true));
    }

    /** A trip of Inês whose charge the sandbox declined, on her default test card (BR8). */
    private Payment pendingTripPayment() {
        PaymentMethod card = new PaymentMethod(INES, FakePaymentAdapter.APPROVED_CARD, "4242");
        card.makeDefault();
        paymentMethodRepository.save(card);
        Station central = stationRepository.save(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        Vehicle ebike = vehicleRepository.save(new Vehicle("EB-01", VehicleType.E_BIKE, 80,
                central));
        Trip trip = tripRepository.save(new Trip(INES, ebike, ENDED_AT));
        Payment payment = new Payment(PaymentType.TRIP, PENDING_AMOUNT, card, trip, ENDED_AT);
        payment.markDeclined();
        return paymentRepository.save(payment);
    }
}