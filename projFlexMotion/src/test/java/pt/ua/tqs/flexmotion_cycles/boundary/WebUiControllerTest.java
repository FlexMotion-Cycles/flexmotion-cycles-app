package pt.ua.tqs.flexmotion_cycles.boundary;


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
    @Requirement("FM-54")
    void homePageIsPublic() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("home"))
                .andExpect(content().string(containsString("<title>FlexMotion Cycles</title>")));
    }

    @Test
    @Requirement("FM-54")
    void loginPageIsPublic() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"))
                .andExpect(content().string(containsString("Log in")));
    }

    @Test
    @Requirement("FM-54")
    void findAnEbikePageIsPublic() throws Exception {
        mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andExpect(view().name("stations"))
                .andExpect(content().string(containsString("Find an e-bike")));
    }

    @Test
    @Requirement("FM-54")
    void navigationMarksOnlyTheCurrentPage() throws Exception {
        String html = mockMvc.perform(get("/stations"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html)
                .containsPattern("href=\"/stations\"\\s+aria-current=\"page\"")
                .doesNotContainPattern("href=\"/\"\\s+aria-current");
    }

    @Test
    @Requirement("FM-54")
    void pagesLoadTheDesignSystemAndTheSharedScripts() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/css/tokens.css\"")))
                .andExpect(content().string(containsString("gsap@3.15.1/dist/gsap.min.js")))
                .andExpect(content().string(
                        containsString("<script type=\"module\" src=\"/js/app.js\">")));
    }

    @Test
    @Requirement("FM-54")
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
    @Requirement("FM-54")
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
    @Requirement("FM-54")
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

    @Test
    @Requirement("FM-54")
    void otherPathsStillRequireAuthentication() throws Exception {
        mockMvc.perform(get("/admin"))
                .andExpect(status().isUnauthorized());
    }
}