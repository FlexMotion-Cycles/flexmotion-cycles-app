package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import pt.ua.tqs.flexmotion_cycles.services.AccountService;
import pt.ua.tqs.flexmotion_cycles.services.LoginService;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountLockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailAlreadyRegisteredException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidConfirmationLinkException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidCredentialsException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NotificationFailedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UnderageException;

/** The account endpoints are public: these requests carry no credentials. */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    private static final String SIGN_UP_URL = "/api/auth/signup";
    private static final String CONFIRM_EMAIL_URL = "/api/auth/confirm-email";
    private static final String LOGIN_URL = "/api/auth/login";
    private static final String NAME = "Inês Moura";
    private static final String EMAIL = "ines@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final LocalDate BIRTH_DATE = LocalDate.of(1995, 3, 14);
    private static final String LOGIN_BODY =
            "{\"email\": \"" + EMAIL + "\", \"password\": \"" + PASSWORD + "\"}";
    private static final Instant EXPIRES_AT = Instant.parse("2026-11-30T14:00:00Z");
    private static final Instant LOCKED_UNTIL = Instant.parse("2026-11-30T10:15:00Z");

    private final MockMvc mockMvc;

    @MockitoBean
    private AccountService accountService;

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
        User ines = ines();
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

    @Test
    @Requirement("FM-19")
    void signUpCreatesTheAccountWithAnUnverifiedEmail() throws Exception {
        when(accountService.register(NAME, EMAIL, BIRTH_DATE, PASSWORD)).thenReturn(ines());

        signUp(signUpBody(NAME, EMAIL, BIRTH_DATE.toString(), PASSWORD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.role").value("END_USER"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "email", "birthDate", "password"})
    @Requirement("FM-19")
    void signUpWithoutARequiredFieldIsRejected(String missingField) throws Exception {
        Map<String, String> fields =
                new HashMap<>(signUpFields(NAME, EMAIL, BIRTH_DATE.toString(), PASSWORD));
        fields.remove(missingField);

        signUp(json(fields)).andExpect(status().isBadRequest());

        verifyNoInteractions(accountService);
    }

    @Test
    @Requirement("FM-19")
    void passwordWithSevenCharactersIsRejected() throws Exception {
        signUp(signUpBody(NAME, EMAIL, BIRTH_DATE.toString(), "1234567"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(accountService);
    }

    @Test
    @Requirement("FM-19")
    void passwordWithEightCharactersIsAccepted() throws Exception {
        when(accountService.register(NAME, EMAIL, BIRTH_DATE, "12345678")).thenReturn(ines());

        signUp(signUpBody(NAME, EMAIL, BIRTH_DATE.toString(), "12345678"))
                .andExpect(status().isCreated());
    }

    @Test
    @Requirement("FM-19")
    void invalidEmailIsRejected() throws Exception {
        signUp(signUpBody(NAME, "not-an-email", BIRTH_DATE.toString(), PASSWORD))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(accountService);
    }

    @Test
    @Requirement("FM-19")
    void underageUserIsRefused() throws Exception {
        when(accountService.register(NAME, EMAIL, BIRTH_DATE, PASSWORD))
                .thenThrow(new UnderageException(18));

        signUp(signUpBody(NAME, EMAIL, BIRTH_DATE.toString(), PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("You must be at least 18 years old to create an account"));
    }

    @Test
    @Requirement("FM-19")
    void emailAlreadyRegisteredReturnsConflict() throws Exception {
        when(accountService.register(NAME, EMAIL, BIRTH_DATE, PASSWORD))
                .thenThrow(new EmailAlreadyRegisteredException());

        signUp(signUpBody(NAME, EMAIL, BIRTH_DATE.toString(), PASSWORD))
                .andExpect(status().isConflict());
    }

    @Test
    @Requirement("FM-19")
    void emailThatCannotBeSentReturnsBadGateway() throws Exception {
        when(accountService.register(NAME, EMAIL, BIRTH_DATE, PASSWORD))
                .thenThrow(new NotificationFailedException("mail server down", null));

        signUp(signUpBody(NAME, EMAIL, BIRTH_DATE.toString(), PASSWORD))
                .andExpect(status().isBadGateway());
    }

    @Test
    @Requirement("FM-19")
    void confirmationLinkVerifiesTheEmail() throws Exception {
        User ines = ines();
        ines.confirmEmail();
        when(accountService.confirmEmail("one-time-token")).thenReturn(ines);

        confirmEmail("{\"token\": \"one-time-token\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    @Requirement("FM-19")
    void usedOrUnknownConfirmationLinkIsRejected() throws Exception {
        when(accountService.confirmEmail("used-token"))
                .thenThrow(new InvalidConfirmationLinkException());

        confirmEmail("{\"token\": \"used-token\"}").andExpect(status().isBadRequest());
    }

    @Test
    @Requirement("FM-19")
    void confirmationWithoutATokenIsRejected() throws Exception {
        confirmEmail("{}").andExpect(status().isBadRequest());

        verifyNoInteractions(accountService);
    }

    private ResultActions login(String body) throws Exception {
        return mockMvc.perform(post(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions signUp(String body) throws Exception {
        return mockMvc.perform(post(SIGN_UP_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions confirmEmail(String body) throws Exception {
        return mockMvc.perform(post(CONFIRM_EMAIL_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static Map<String, String> signUpFields(String name, String email,
            String birthDate, String password) {
        return Map.of("name", name, "email", email, "birthDate", birthDate, "password", password);
    }

    private static String signUpBody(String name, String email, String birthDate,
            String password) {
        return json(signUpFields(name, email, birthDate, password));
    }

    private static String json(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(field -> "\"" + field.getKey() + "\": \"" + field.getValue() + "\"")
                .collect(Collectors.joining(", ", "{", "}"));
    }

    private static User ines() {
        return new User(NAME, EMAIL, "hashed-password", BIRTH_DATE);
    }
}