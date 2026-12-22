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
import org.springframework.test.context.ActiveProfiles;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import com.microsoft.playwright.options.AriaRole;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.notification.FakeNotificationAdapter;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.services.AccountService;

/**
 * The email confirmation of US-01 (FM-19) in a real browser: opening the link does not use it
 * up, Inês confirms her email with the button, the link works only once (BR2), a link without
 * its token is explained, and the page passes the automated WCAG 2.1 AA checks (axe).
 * Profile e2e: mvn verify -Pe2e.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class ConfirmEmailPageE2E extends PageE2ESupport {

    private static final String INES = "ines.confirm@valeclaro.test";
    private static final String NAME = "Inês Carvalho";
    private static final String PASSWORD = "correct-horse";
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 3, 14);
    private static final String TOKEN_PARAMETER = "token=";
    private static final String CONFIRM_EMAIL_API = "**/api/auth/confirm-email";

    private final AccountService accountService;
    private final UserRepository userRepository;
    private final FakeNotificationAdapter notifications;
    private final int port;

    @Autowired
    ConfirmEmailPageE2E(AccountService accountService, UserRepository userRepository,
            FakeNotificationAdapter notifications, @Value("${local.server.port}") int port) {
        this.accountService = accountService;
        this.userRepository = userRepository;
        this.notifications = notifications;
        this.port = port;
    }

    /** The database is shared with other ITs: only this test's account is removed. */
    @BeforeEach
    @AfterEach
    void cleanUp() {
        userRepository.findByEmail(INES).ifPresent(userRepository::delete);
        notifications.reset();
    }

    /** BR2: opening the link uses nothing up; the token is sent when Inês presses the button. */
    @Test
    @Requirement("FM-19")
    void inesConfirmsHerEmailWithTheLinkSheReceived() {
        String token = inesSignsUp();
        openAnonymously(port, "/confirm-email?" + TOKEN_PARAMETER + token);
        assertThat(page).hasURL(Pattern.compile(".*/confirm-email$"));
        Assertions.assertThat(emailVerified()).isFalse();
        assertNoViolations("confirm email");

        confirm();

        assertThat(page.getByRole(AriaRole.STATUS)
                .filter(new Locator.FilterOptions().setHasText("Your email is confirmed.")))
                .isVisible();
        assertThat(page.getByRole(AriaRole.MAIN).getByRole(AriaRole.LINK,
                new Locator.GetByRoleOptions().setName("Log in"))).isVisible();
        Assertions.assertThat(emailVerified()).isTrue();
    }

    /** BR2: the confirmation link works only once. */
    @Test
    @Requirement("FM-19")
    void aLinkThatWasAlreadyUsedIsRefused() {
        String token = inesSignsUp();
        accountService.confirmEmail(token);
        openAnonymously(port, "/confirm-email?" + TOKEN_PARAMETER + token);

        confirm();

        assertThat(page.getByRole(AriaRole.ALERT))
                .hasText("This confirmation link is not valid or was already used");
        assertThat(confirmButton()).isVisible();
    }

    @Test
    @Requirement("FM-19")
    void aLinkWithoutItsTokenIsExplained() {
        openAnonymously(port, "/confirm-email");

        confirmButton().click();

        assertThat(page.getByRole(AriaRole.ALERT))
                .hasText("This link is not complete. Open the link in the email again.");
    }

    /** Signs Inês up and returns the token of the link the fake mail server got. */
    private String inesSignsUp() {
        accountService.register(NAME, INES, BIRTH_DATE, PASSWORD);
        String link = notifications.lastConfirmationLinkFor(INES).orElseThrow();
        return link.substring(link.indexOf(TOKEN_PARAMETER) + TOKEN_PARAMETER.length());
    }

    /** Presses the button and waits for the API's answer before the next step. */
    private void confirm() {
        page.waitForResponse(CONFIRM_EMAIL_API, () -> confirmButton().click());
    }

    private Locator confirmButton() {
        return page.getByRole(AriaRole.BUTTON,
                new Page.GetByRoleOptions().setName("Confirm my email").setExact(true));
    }

    private boolean emailVerified() {
        return userRepository.findByEmail(INES).orElseThrow().isEmailVerified();
    }
}
