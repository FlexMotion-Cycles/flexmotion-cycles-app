package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.AccessToken;
import pt.ua.tqs.flexmotion_cycles.services.LoginService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountLockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidCredentialsException;

/** The login endpoint is public: these requests carry no credentials. */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    private static final String LOGIN_URL = "/api/auth/login";
    private static final String EMAIL = "ines@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final String LOGIN_BODY =
            "{\"email\": \"" + EMAIL + "\", \"password\": \"" + PASSWORD + "\"}";
    private static final Instant EXPIRES_AT = Instant.parse("2026-11-30T14:00:00Z");
    private static final Instant LOCKED_UNTIL = Instant.parse("2026-11-30T10:15:00Z");

    private final MockMvc mockMvc;

    @MockitoBean
    private LoginService loginService;

    @MockitoBean
    private TokenService tokenService;

    @Autowired
    AuthControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @Requirement("FM-19")
    void loginReturnsTheTokenAndTheAccount() throws Exception {
        User ines = new User("Inês", EMAIL, "hashed-password", LocalDate.of(1995, 3, 14));
        when(loginService.login(EMAIL, PASSWORD)).thenReturn(ines);
        when(tokenService.issue(ines)).thenReturn(new AccessToken("signed.jwt.value", EXPIRES_AT));

        login(LOGIN_BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("signed.jwt.value"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-30T14:00:00Z"))
                .andExpect(jsonPath("$.user.email").value(EMAIL))
                .andExpect(jsonPath("$.user.role").value("END_USER"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    @Test
    @Requirement("FM-19")
    void wrongDetailsReturnUnauthorized() throws Exception {
        when(loginService.login(EMAIL, PASSWORD)).thenThrow(new InvalidCredentialsException());

        login(LOGIN_BODY)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("The email or password is not correct"));
    }

    @Test
    @Requirement("FM-19")
    void lockedAccountReturnsLockedWithTheEndOfTheLock() throws Exception {
        when(loginService.login(EMAIL, PASSWORD))
                .thenThrow(new AccountLockedException(LOCKED_UNTIL));

        login(LOGIN_BODY)
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.lockedUntil").value("2026-11-30T10:15:00Z"));
    }

    @Test
    @Requirement("FM-19")
    void missingPasswordIsRejected() throws Exception {
        login("{\"email\": \"" + EMAIL + "\"}").andExpect(status().isBadRequest());

        verifyNoInteractions(loginService, tokenService);
    }

    private ResultActions login(String body) throws Exception {
        return mockMvc.perform(post(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}