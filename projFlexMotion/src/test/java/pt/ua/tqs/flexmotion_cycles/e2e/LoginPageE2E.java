package pt.ua.tqs.flexmotion_cycles.e2e;

import java.time.LocalDate;
import java.util.regex.Pattern;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import com.microsoft.playwright.options.AriaRole;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;

/**
 * The login of US-01 (FM-19) in a real browser: Inês logs in and lands on the page she came
 * from, empty fields and wrong passwords are explained, the third wrong password locks the
 * account (BR3), and the page passes the automated WCAG 2.1 AA checks (axe).
 * Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class LoginPageE2E extends PageE2ESupport {

    private static final String INES = "ines.login@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final String WRONG_PASSWORD = "wrong-horse";
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 3, 14);
    private static final String LOGIN_API = "**/api/auth/login";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final int port;

    @Autowired
    LoginPageE2E(UserRepository userRepository, PasswordEncoder passwordEncoder,
            @Value("${local.server.port}") int port) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.port = port;
    }

    /** The database is shared with other ITs: only this test's account is replaced. */
    @BeforeEach
    void setUp() {
        deleteInes();
        userRepository.save(new User("Inês Carvalho", INES, passwordEncoder.encode(PASSWORD),
                BIRTH_DATE));
    }

    @AfterEach
    void deleteInes() {
        userRepository.findByEmail(INES).ifPresent(userRepository::delete);
    }

    /** A rider with no page to go back to lands on Find an e-bike. */
    @Test
    @Requirement("FM-19")
    void inesLogsInAndLandsOnFindAnEBike() {
        openAnonymously(port, "/login");
        assertNoViolations("login");

        logIn(PASSWORD);

        assertThat(page).hasURL(Pattern.compile(".*/stations$"));
        assertThat(page.getByRole(AriaRole.HEADING,
                new Page.GetByRoleOptions().setName("Find an e-bike"))).isVisible();
    }

    /** A visitor sent to the login page is told why and taken back afterwards. */
    @Test
    @Requirement("FM-19")
    void aVisitorSentToTheLoginPageGoesBackToTheDashboard() {
        openAnonymously(port, "/dashboard");
        assertThat(page).hasURL(
                Pattern.compile(".*/login\\?next=%2Fdashboard&reason=required$"));
        assertThat(page.getByText("Please log in to continue.")).isVisible();

        logIn(PASSWORD);

        assertThat(page).hasURL(Pattern.compile(".*/dashboard$"));
    }

    @Test
    @Requirement("FM-19")
    void emptyFieldsAreExplainedNextToEachField() {
        openAnonymously(port, "/login");

        logInButton().click();

        assertThat(page.getByText("Enter your email.")).isVisible();
        assertThat(page.getByText("Enter your password.")).isVisible();
        assertThat(emailField()).hasAttribute("aria-invalid", "true");
        assertThat(page).hasURL(Pattern.compile(".*/login$"));
    }

    /** BR3: the third wrong password locks the account, even for the right password. */
    @Test
    @Requirement("FM-19")
    void theThirdWrongPasswordLocksInesAccount() {
        openAnonymously(port, "/login");

        logIn(WRONG_PASSWORD);
        assertThat(errorAlert()).hasText("The email or password is not correct.");
        logIn(WRONG_PASSWORD);
        logIn(WRONG_PASSWORD);
        assertThat(errorAlert()).containsText("Too many failed attempts. You can try again at");
        logIn(PASSWORD);

        assertThat(errorAlert()).containsText("Too many failed attempts.");
        assertThat(page).hasURL(Pattern.compile(".*/login$"));
        Assertions.assertThat(userRepository.findByEmail(INES).orElseThrow().getLockedUntil())
                .isNotNull();
    }

    /** Fills the form as Inês and waits for the API's answer before the next step. */
    private void logIn(String password) {
        emailField().fill(INES);
        page.getByLabel("Password", new Page.GetByLabelOptions().setExact(true))
                .fill(password);
        page.waitForResponse(LOGIN_API, () -> logInButton().click());
    }

    private Locator emailField() {
        return page.getByLabel("Email", new Page.GetByLabelOptions().setExact(true));
    }

    private Locator logInButton() {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Log in").setExact(true));
    }

    private Locator errorAlert() {
        return page.getByRole(AriaRole.ALERT);
    }
}
