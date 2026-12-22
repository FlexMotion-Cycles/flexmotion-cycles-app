package pt.ua.tqs.flexmotion_cycles.e2e;

import java.util.List;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;

import com.deque.html.axecore.playwright.AxeBuilder;
import com.deque.html.axecore.results.AxeResults;
import com.deque.html.axecore.results.Rule;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.ReducedMotion;

import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.AccessToken;

/**
 * What the browser tests of a page share: one Chromium per test class, a fresh context per
 * test (reduced motion, no CDN), a user logged in as the login page does it and the automated
 * WCAG 2.1 AA checks (axe).
 */
abstract class PageE2ESupport {

    private static final List<String> WCAG_21_AA =
            List.of("wcag2a", "wcag2aa", "wcag21a", "wcag21aa");
    /** The layout loads GSAP from a CDN; the tests never call public services. */
    private static final String CDN = "https://cdn.jsdelivr.net/**";
    /** Where the web UI keeps the session after logging in (static/js/core/auth.js). */
    private static final String SESSION_KEY = "fm.session";

    private static Playwright playwright;
    private static Browser browser;

    protected BrowserContext context;
    protected Page page;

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

    @AfterEach
    void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    /** Opens the path with nobody logged in, as a visitor arrives. */
    protected void openAnonymously(int port, String path) {
        newContext(port);
        page = context.newPage();
        page.navigate(path);
    }

    /** Opens the path with the user logged in: the token is stored as the login page does. */
    protected void openAs(int port, User user, AccessToken token, String path) {
        newContext(port);
        String session = """
                {"token":"%s","expiresAt":"%s","user":{"name":"%s","email":"%s","role":"%s"}}"""
                .formatted(token.value(), token.expiresAt(), user.getName(), user.getEmail(),
                        user.getRole());
        context.addInitScript(
                "window.sessionStorage.setItem('%s', '%s');".formatted(SESSION_KEY, session));
        page = context.newPage();
        page.navigate(path);
    }

    private void newContext(int port) {
        context = browser.newContext(new Browser.NewContextOptions()
                .setBaseURL("http://localhost:" + port)
                .setReducedMotion(ReducedMotion.REDUCE));
        context.route(CDN, Route::abort);
    }

    protected void assertNoViolations(String pageName) {
        AxeResults results = new AxeBuilder(page).withTags(WCAG_21_AA).analyze();
        Assertions.assertThat(results.getViolations())
                .as("axe WCAG 2.1 AA violations on the %s page", pageName)
                .extracting(Rule::getId)
                .isEmpty();
    }
}