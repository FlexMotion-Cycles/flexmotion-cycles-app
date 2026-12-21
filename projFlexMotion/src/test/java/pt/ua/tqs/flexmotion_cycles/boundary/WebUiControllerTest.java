package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;

/** The web UI pages render for anonymous visitors (no credentials sent). */
@WebMvcTest(WebUiController.class)
@Import(SecurityConfig.class)
class WebUiControllerTest {

    private final MockMvc mockMvc;

    @Autowired
    WebUiControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void homePageIsPublic() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("home"))
                .andExpect(content().string(containsString("<title>FlexMotion Cycles</title>")));
    }

    @Test
    void loginPageIsPublic() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"))
                .andExpect(content().string(containsString("Log in")));
    }

    @Test
    void findAnEbikePageIsPublic() throws Exception {
        mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andExpect(view().name("stations"))
                .andExpect(content().string(containsString("Find an e-bike")));
    }

    @Test
    void navigationMarksOnlyTheCurrentPage() throws Exception {
        String html = mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .containsPattern("href=\"/stations\"\\s+aria-current=\"page\"")
                .doesNotContainPattern("href=\"/\"\\s+aria-current");
    }

    @Test
    void pagesLoadTheDesignSystemAndTheSharedScripts() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/css/tokens.css\"")))
                .andExpect(content().string(containsString("gsap@3.15.1/dist/gsap.min.js")))
                .andExpect(content().string(
                        containsString("<script type=\"module\" src=\"/js/app.js\">")));
    }

    @Test
    void homePageLinksToFindAnEbikeAndLoadsItsOwnScript() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .containsPattern("class=\"btn btn--primary btn--lg\"\\s+href=\"/stations\"")
                .contains("href=\"#how-it-works\"", "id=\"how-it-works\"")
                .contains("href=\"/css/pages/home.css\"")
                .contains("<script type=\"module\" src=\"/js/pages/home.js\">");
    }

    @Test
    void findAnEbikePageHasTheListTemplatesAndTheUnlockDialog() throws Exception {
        mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-station-template")))
                .andExpect(content().string(containsString("data-ebike-template")))
                .andExpect(content().string(containsString("<dialog class=\"dialog\"")))
                .andExpect(content().string(containsString("aria-live=\"polite\" data-summary")))
                .andExpect(content().string(
                        containsString("<script type=\"module\" src=\"/js/pages/stations.js\">")));
    }

    @Test
    void loginPageHasALabelledFormAndItsOwnScript() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("for=\"login-email\"")))
                .andExpect(content().string(containsString("autocomplete=\"username\"")))
                .andExpect(content().string(containsString("autocomplete=\"current-password\"")))
                .andExpect(content().string(containsString("href=\"/css/pages/login.css\"")))
                .andExpect(content().string(
                        containsString("<script type=\"module\" src=\"/js/pages/login.js\">")));
    }

    @Test
    @Requirement("FM-19")
    void signUpPageAsksForTheFourRequiredFields() throws Exception {
        mockMvc.perform(get("/signup"))
                .andExpect(status().isOk())
                .andExpect(view().name("signup"))
                .andExpect(content().string(containsString("for=\"signup-name\"")))
                .andExpect(content().string(containsString("for=\"signup-email\"")))
                .andExpect(content().string(containsString("for=\"signup-birth-date\"")))
                .andExpect(content().string(containsString("for=\"signup-password\"")))
                .andExpect(content().string(containsString("autocomplete=\"new-password\"")))
                .andExpect(content().string(containsString("minlength=\"8\"")))
                .andExpect(content().string(
                        containsString("<script type=\"module\" src=\"/js/pages/signup.js\">")));
    }

    @Test
    @Requirement("FM-19")
    void confirmEmailPageSendsTheTokenOnlyWhenTheUserConfirms() throws Exception {
        mockMvc.perform(get("/confirm-email").param("token", "one-time-token"))
                .andExpect(status().isOk())
                .andExpect(view().name("confirm-email"))
                .andExpect(content().string(containsString("data-confirm-form")))
                .andExpect(content().string(containsString("Confirm my email")))
                .andExpect(content().string(containsString(
                        "<script type=\"module\" src=\"/js/pages/confirm-email.js\">")));
    }

    @Test
    @Requirement("FM-19")
    void loginPageLinksToTheSignUpPage() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/signup\"")));
    }

    /** /admin is now a page shell; any path that is not a page still needs a login. */
    @Test
    void otherPathsStillRequireAuthentication() throws Exception {
        mockMvc.perform(get("/settings"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Requirement("FM-31")
    void dashboardPageIsPublicAndLoadsItsOwnStyleAndScript() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard"))
                .andExpect(content().string(containsString("My dashboard")))
                .andExpect(content().string(containsString("href=\"/css/pages/dashboard.css\"")))
                .andExpect(content().string(containsString(
                        "<script type=\"module\" src=\"/js/pages/dashboard.js\">")));
    }

    @Test
    @Requirement("FM-31")
    void navigationLinksToTheDashboardAndMarksItOnlyThere() throws Exception {
        String dashboard = mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String stations = mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(dashboard)
                .containsPattern("href=\"/dashboard\"\\s+aria-current=\"page\"")
                .doesNotContainPattern("href=\"/stations\"\\s+aria-current");
        assertThat(stations)
                .contains("href=\"/dashboard\"")
                .doesNotContainPattern("href=\"/dashboard\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-24")
    void dashboardPageHasASectionForAccessibleBookings() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "<h2 id=\"bookings-title\">Accessible bookings</h2>")))
                .andExpect(content().string(containsString("data-bookings")));
    }

    @Test
    @Requirement("FM-34")
    void accessiblePageIsPublicAndLoadsItsOwnStyleAndScript() throws Exception {
        mockMvc.perform(get("/accessible"))
                .andExpect(status().isOk())
                .andExpect(view().name("accessible"))
                .andExpect(content().string(containsString("Book an accessible vehicle")))
                .andExpect(content().string(containsString("href=\"/css/pages/accessible.css\"")))
                .andExpect(content().string(containsString(
                        "<script type=\"module\" src=\"/js/pages/accessible.js\">")));
    }

    /** Accessibility (US-16): a native radio group, labelled fields and errors tied to them. */
    @Test
    @Requirement("FM-34")
    void accessiblePageHasATypeRadioGroupAndALabelledBookingForm() throws Exception {
        String html = mockMvc.perform(get("/accessible"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("<fieldset", "<legend", "type=\"radio\"", "data-type-template")
                .contains("for=\"booking-day\"", "for=\"booking-start\"", "for=\"booking-end\"",
                        "for=\"booking-return\"")
                .contains("aria-describedby=\"booking-day-error\"",
                        "aria-describedby=\"booking-return-error\"")
                .contains("aria-live=\"polite\" data-summary", "<dialog class=\"dialog\"");
    }

    /** US-17: the passenger fields are labelled and the privacy of health data is stated. */
    @Test
    @Requirement("FM-35")
    void accessiblePageHasLabelledPassengerFields() throws Exception {
        String html = mockMvc.perform(get("/accessible"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("for=\"booking-passenger\"", "for=\"booking-wheelchair\"",
                        "for=\"booking-notes\"")
                .contains("aria-describedby=\"booking-passenger-error\"",
                        "aria-describedby=\"booking-needs-error\"",
                        "aria-describedby=\"booking-privacy\"")
                .contains("Support needs (choose at least one)", "data-need-template")
                .contains("Only the technicians of the pick-up");
    }

    @Test
    @Requirement("FM-34")
    void navigationLinksToTheAccessiblePageAndMarksItOnlyThere() throws Exception {
        String accessible = mockMvc.perform(get("/accessible"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String stations = mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(accessible)
                .containsPattern("href=\"/accessible\"\\s+aria-current=\"page\"")
                .doesNotContainPattern("href=\"/stations\"\\s+aria-current");
        assertThat(stations)
                .contains("href=\"/accessible\"")
                .doesNotContainPattern("href=\"/accessible\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-23")
    void operatorPageIsPublicAndLoadsItsOwnStyleAndScript() throws Exception {
        mockMvc.perform(get("/operator"))
                .andExpect(status().isOk())
                .andExpect(view().name("operator"))
                .andExpect(content().string(containsString("Operator dashboard")))
                .andExpect(content().string(containsString("data-sla-alert")))
                .andExpect(content().string(containsString(
                        "<h2 id=\"swaps-title\">Battery-swap tasks</h2>")))
                .andExpect(content().string(containsString("href=\"/css/pages/operator.css\"")))
                .andExpect(content().string(containsString(
                        "<script type=\"module\" src=\"/js/pages/operator.js\">")));
    }

    @Test
    @Requirement("FM-23")
    void operatorLinkStartsHiddenAndIsMarkedOnlyOnTheOperatorPage() throws Exception {
        String operator = mockMvc.perform(get("/operator"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(home)
                .containsPattern("<li data-requires-role=\"OPERATOR\" hidden>"
                        + "<a class=\"site-nav__link\"\\s+href=\"/operator\"")
                .doesNotContainPattern("href=\"/operator\"\\s+aria-current");
        assertThat(operator)
                .containsPattern("href=\"/operator\"\\s+aria-current=\"page\"");
    }

    @Test
    @Requirement("FM-36")
    void hubPageIsPublicAndLoadsItsOwnStyleAndScript() throws Exception {
        mockMvc.perform(get("/hub"))
                .andExpect(status().isOk())
                .andExpect(view().name("hub"))
                .andExpect(content().string(containsString("Hub agenda")))
                .andExpect(content().string(containsString("data-return-dialog")))
                .andExpect(content().string(containsString("href=\"/css/pages/hub.css\"")))
                .andExpect(content().string(containsString(
                        "<script type=\"module\" src=\"/js/pages/hub.js\">")));
    }

    /** The link is shown by js/core/ui.js to operators only; the API checks the hub. */
    @Test
    @Requirement("FM-36")
    void hubLinkStartsHiddenAndIsMarkedOnlyOnTheHubPage() throws Exception {
        String hub = mockMvc.perform(get("/hub"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(home)
                .containsPattern("<li data-requires-role=\"OPERATOR\" hidden>"
                        + "<a class=\"site-nav__link\"\\s+href=\"/hub\"")
                .doesNotContainPattern("href=\"/hub\"\\s+aria-current");
        assertThat(hub)
                .containsPattern("href=\"/hub\"\\s+aria-current=\"page\"")
                .doesNotContainPattern("href=\"/operator\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-20")
    void riderLinksAreMarkedSoThatStaffDoNotSeeThem() throws Exception {
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        for (String page : List.of("/stations", "/accessible", "/dashboard", "/payments")) {
            assertThat(home).containsPattern("<li data-rider-only>"
                    + "<a class=\"site-nav__link\"\\s+href=\"" + page + "\"");
        }
    }

    /** US-19: the agenda offers the no-show behind a confirmation that states BR22. */
    @Test
    @Requirement("FM-37")
    void hubPageAsksToConfirmANoShow() throws Exception {
        mockMvc.perform(get("/hub"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-no-show-dialog")))
                .andExpect(content().string(containsString("data-no-show hidden")))
                .andExpect(content().string(containsString(
                        "the fixed price is not refunded")));
    }

    @Test
    @Requirement("FM-38")
    void maintenancePageIsPublicAndHasTheTicketFormAndDamageDialog() throws Exception {
        String html = mockMvc.perform(get("/maintenance"))
                .andExpect(status().isOk())
                .andExpect(view().name("maintenance"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-open-form", "for=\"ticket-vehicle\"",
                        "for=\"ticket-description\"", "data-damage-dialog", "for=\"damage-cost\"")
                .contains("<script type=\"module\" src=\"/js/pages/maintenance.js\">")
                .containsPattern("href=\"/maintenance\"\\s+aria-current=\"page\"");
    }

    /** The link is shown by js/core/ui.js to operators only; the API checks the role. */
    @Test
    @Requirement("FM-38")
    void maintenanceLinkIsForOperatorsOnly() throws Exception {
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(home)
                .containsPattern("<li data-requires-role=\"OPERATOR\" hidden>"
                        + "<a class=\"site-nav__link\"\\s+href=\"/maintenance\"")
                .doesNotContainPattern("href=\"/maintenance\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-22")
    void fleetPageIsPublicAndAsksBeforeRemovingAVehicle() throws Exception {
        String html = mockMvc.perform(get("/fleet"))
                .andExpect(status().isOk())
                .andExpect(view().name("fleet"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-vehicles", "data-remove-dialog", "for good?")
                .contains("data-vehicle-form", "for=\"vehicle-code\"", "for=\"vehicle-station\"")
                .contains("data-station-form", "for=\"station-name\"", "for=\"station-capacity\"")
                .contains("<script type=\"module\" src=\"/js/pages/fleet.js\">")
                .containsPattern("href=\"/fleet\"\\s+aria-current=\"page\"");
    }

    /** The link is shown by js/core/ui.js to operators only; the API checks the role. */
    @Test
    @Requirement("FM-22")
    void fleetLinkIsForOperatorsOnly() throws Exception {
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(home)
                .containsPattern("<li data-requires-role=\"OPERATOR\" hidden>"
                        + "<a class=\"site-nav__link\"\\s+href=\"/fleet\"")
                .doesNotContainPattern("href=\"/fleet\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-41")
    void clientPageIsPublicAndHasTheIndicatorsAndRulesOfUse() throws Exception {
        String html = mockMvc.perform(get("/client"))
                .andExpect(status().isOk())
                .andExpect(view().name("client"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-period-form", "for=\"period-from\"", "for=\"period-to\"")
                .contains("data-trip-form", "for=\"max-trip\"", "min=\"15\"", "max=\"240\"")
                .contains("data-station-rules", "data-needs", "data-need-form", "for=\"need-name\"")
                .contains("<script type=\"module\" src=\"/js/pages/client.js\">")
                .containsPattern("href=\"/client\"\\s+aria-current=\"page\"");
    }

    /** The link is shown by js/core/ui.js to the client manager only; the API checks it. */
    @Test
    @Requirement("FM-41")
    void clientLinkIsForTheClientManagerOnly() throws Exception {
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(home)
                .containsPattern("<li data-requires-role=\"CLIENT_MANAGER\" hidden>"
                        + "<a class=\"site-nav__link\"\\s+href=\"/client\"")
                .doesNotContainPattern("href=\"/client\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-20")
    void adminPageIsPublicAndListsTheAccounts() throws Exception {
        String html = mockMvc.perform(get("/admin"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-accounts", "for=\"account-search\"", "data-hubs")
                .contains("<script type=\"module\" src=\"/js/pages/admin.js\">")
                .containsPattern("href=\"/admin\"\\s+aria-current=\"page\"");
    }

    /** The link is shown by js/core/ui.js to the admin only; the API checks the role. */
    @Test
    @Requirement("FM-20")
    void adminLinkIsForTheAdminOnly() throws Exception {
        String home = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(home)
                .containsPattern("<li data-requires-role=\"ADMIN\" hidden>"
                        + "<a class=\"site-nav__link\"\\s+href=\"/admin\"")
                .doesNotContainPattern("href=\"/admin\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-32")
    void paymentsPageIsPublicAndLoadsItsOwnScript() throws Exception {
        mockMvc.perform(get("/payments"))
                .andExpect(status().isOk())
                .andExpect(view().name("payments"))
                .andExpect(content().string(containsString("<h2 id=\"cards-title\">")))
                .andExpect(content().string(containsString(
                        "<script type=\"module\" src=\"/js/pages/payments.js\">")));
    }

    /** BR2: the card comes from the sandbox's test cards; no card number is asked for. */
    @Test
    @Requirement("FM-32")
    void paymentsPageLinksASandboxTestCard() throws Exception {
        String html = mockMvc.perform(get("/payments"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-card-form", "for=\"card-token\"", "value=\"pm_card_visa\"")
                .containsPattern("href=\"/payments\"\\s+aria-current=\"page\"")
                .doesNotContain("type=\"number\"");
    }

    @Test
    @Requirement("FM-29")
    void findAnEbikePageOffersToReserveOrUnlockEachEbike() throws Exception {
        mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-action=\"reserve\">Reserve<")))
                .andExpect(content().string(containsString("data-action=\"unlock\">Unlock<")))
                .andExpect(content().string(containsString("data-ebike-dialog")));
    }

    /** US-20: the report has a labelled, required description with its error tied to it. */
    @Test
    @Requirement("FM-38")
    void dashboardPageHasALabelledDamageReportForm() throws Exception {
        String html = mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .contains("data-damage-dialog", "for=\"damage-description\"",
                        "id=\"damage-description-error\"")
                .containsPattern("(?s)<textarea[^>]*id=\"damage-description\"[^>]*required")
                .contains("data-report hidden>Report damage</button>");
    }
}