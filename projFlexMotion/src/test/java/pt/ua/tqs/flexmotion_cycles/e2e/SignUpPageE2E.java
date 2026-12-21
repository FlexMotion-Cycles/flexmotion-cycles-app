package pt.ua.tqs.flexmotion_cycles.e2e;

import java.time.Clock;
import java.time.LocalDate;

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
import pt.ua.tqs.flexmotion_cycles.adapters.notification.FakeNotificationAdapter;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * The sign-up of US-01 (FM-19) in a real browser: Inês creates an account on the day she turns
 * 18 and is asked to confirm her email, someone turning 18 tomorrow is refused (BR1), a taken
 * email and wrong formats are explained next to their field, and the page passes the automated
 * WCAG 2.1 AA checks (axe). Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class SignUpPageE2E extends PageE2ESupport {

    private static final String INES = "ines.signup@valeclaro.test";
    private static final String NAME = "Inês Carvalho";
    private static final String PASSWORD = "correct-horse";
    private static final int MINIMUM_AGE = 18;
    private static final String SIGN_UP_API = "**/api/auth/signup";

    private final UserRepository userRepository;
    private final FakeNotificationAdapter notifications;
    private final TestAccounts accounts;
    private final Clock clock;
    private final int port;

    @Autowired
    SignUpPageE2E(UserRepository userRepository, FakeNotificationAdapter notifications,
            TokenService tokenService, Clock clock, @Value("${local.server.port}") int port) {
        this.userRepository = userRepository;
        this.notifications = notifications;
        this.accounts = new TestAccounts(userRepository, tokenService);
        this.clock = clock;
        this.port = port;
    }

    /** The database is shared with other ITs: only this test's account is removed. */
    @BeforeEach
    @AfterEach
    void cleanUp() {
        userRepository.findByEmail(INES).ifPresent(userRepository::delete);
        notifications.reset();
    }

    /** BR1: turning 18 today is accepted; the account waits for its email to be confirmed. */
    @Test
    @Requirement("FM-19")
    void inesSignsUpOnTheDaySheTurnsEighteen() {
        openAnonymously(port, "/signup");
        assertNoViolations("sign-up");

        signUp(INES, turnsEighteenInDays(0), PASSWORD);

        assertThat(page.getByRole(AriaRole.STATUS)
                .filter(new Locator.FilterOptions()
                        .setHasText("We sent a confirmation link to " + INES + ".")))
                .isVisible();
        assertThat(page.getByRole(AriaRole.LINK,
                new Page.GetByRoleOptions().setName("Go to log in"))).isVisible();
        assertThat(signUpButton()).isHidden();
        User stored = userRepository.findByEmail(INES).orElseThrow();
        Assertions.assertThat(stored.isEmailVerified()).isFalse();
        Assertions.assertThat(notifications.lastConfirmationLinkFor(INES)).isPresent();
    }

    /** BR1: turning 18 tomorrow is refused and nothing is stored. */
    @Test
    @Requirement("FM-19")
    void someoneTurningEighteenTomorrowIsRefused() {
        openAnonymously(port, "/signup");

        signUp(INES, turnsEighteenInDays(1), PASSWORD);

        assertThat(page.getByRole(AriaRole.ALERT))
                .hasText("You must be at least 18 years old to create an account");
        Assertions.assertThat(userRepository.findByEmail(INES)).isEmpty();
    }

    @Test
    @Requirement("FM-19")
    void anEmailThatAlreadyHasAnAccountIsRefused() {
        accounts.endUser(INES);
        openAnonymously(port, "/signup");

        signUp(INES, turnsEighteenInDays(0), PASSWORD);

        assertThat(page.getByText("An account with this email already exists")).isVisible();
        assertThat(emailField()).hasAttribute("aria-invalid", "true");
        assertThat(emailField()).isFocused();
    }

    /** The password needs at least 8 characters: 7 is refused before reaching the API. */
    @Test
    @Requirement("FM-19")
    void aWrongEmailAndAShortPasswordAreExplainedNextToTheirField() {
        openAnonymously(port, "/signup");

        fillForm("ines-at-valeclaro.test", turnsEighteenInDays(0), "7-chars");
        signUpButton().click();

        assertThat(page.getByText("Enter a valid email, like name@example.com.")).isVisible();
        assertThat(page.getByText("Use at least 8 characters.")).isVisible();
        Assertions.assertThat(userRepository.findByEmail(INES)).isEmpty();
    }

    /** The birth date of someone who turns 18 that many days from today (server clock). */
    private LocalDate turnsEighteenInDays(int days) {
        return LocalDate.now(clock).minusYears(MINIMUM_AGE).plusDays(days);
    }

    /** Fills the form and waits for the API's answer before the next step. */
    private void signUp(String email, LocalDate birthDate, String password) {
        fillForm(email, birthDate, password);
        page.waitForResponse(SIGN_UP_API, () -> signUpButton().click());
    }

    private void fillForm(String email, LocalDate birthDate, String password) {
        page.getByLabel("Full name").fill(NAME);
        emailField().fill(email);
        page.getByLabel("Date of birth").fill(birthDate.toString());
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true))
                .fill(password);
    }

    private Locator emailField() {
        return page.getByLabel("Email", new Page.GetByLabelOptions().setExact(true));
    }

    private Locator signUpButton() {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Create account").setExact(true));
    }
}
