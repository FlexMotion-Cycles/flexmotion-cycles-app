package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.LoginProperties;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountLockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidCredentialsException;

@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    /** Lowest BCrypt cost: keeps the unit tests fast. */
    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder(4);
    private static final String EMAIL = "ines@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final String WRONG_PASSWORD = "wrong-horse";
    private static final String PASSWORD_HASH = ENCODER.encode(PASSWORD);
    private static final LoginProperties LOGIN = new LoginProperties(3, Duration.ofMinutes(15));
    private static final Instant LOCKED_AT = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant LOCK_ENDS_AT = LOCKED_AT.plus(Duration.ofMinutes(15));
    private static final Instant LAST_LOCKED_SECOND = LOCK_ENDS_AT.minusSeconds(1);

    @Mock
    private UserRepository userRepository;

    private User ines;

    @BeforeEach
    void setUp() {
        ines = new User("Inês", EMAIL, PASSWORD_HASH, LocalDate.of(1995, 3, 14));
    }

    @Test
    @Requirement("FM-19")
    void rightPasswordLogsIn() {
        accountExists();

        assertThat(serviceAt(LOCKED_AT).login(EMAIL, PASSWORD)).isSameAs(ines);
    }

    @Test
    @Requirement("FM-19")
    void emailIsMatchedTrimmedAndInLowerCase() {
        accountExists();

        assertThat(serviceAt(LOCKED_AT).login("  Ines@ValeClaro.TEST ", PASSWORD)).isSameAs(ines);
    }

    @Test
    @Requirement("FM-19")
    void unknownEmailIsRefusedLikeAWrongPassword() {
        when(userRepository.findByEmail("nobody@valeclaro.test")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt(LOCKED_AT).login("nobody@valeclaro.test", PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @Requirement("FM-19")
    void wrongPasswordIsRefusedAndCounted() {
        accountExists();

        assertThatThrownBy(() -> serviceAt(LOCKED_AT).login(EMAIL, WRONG_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThat(ines.getFailedLogins()).isEqualTo(1);
    }

    @Test
    @Requirement("FM-19")
    void thirdWrongPasswordLocksTheAccountForFifteenMinutes() {
        accountExists();
        LoginService service = serviceAt(LOCKED_AT);
        failLogins(service, 2);

        assertThatThrownBy(() -> service.login(EMAIL, WRONG_PASSWORD))
                .isInstanceOfSatisfying(AccountLockedException.class, locked ->
                        assertThat(locked.getLockedUntil()).isEqualTo(LOCK_ENDS_AT));
    }

    @Test
    @Requirement("FM-19")
    void rightPasswordIsRefusedAtFourteenMinutesFiftyNine() {
        accountExists();
        failLogins(serviceAt(LOCKED_AT), 3);

        assertThatThrownBy(() -> serviceAt(LAST_LOCKED_SECOND).login(EMAIL, PASSWORD))
                .isInstanceOf(AccountLockedException.class);
    }

    @Test
    @Requirement("FM-19")
    void rightPasswordLogsInAtFifteenMinutes() {
        accountExists();
        failLogins(serviceAt(LOCKED_AT), 3);

        assertThat(serviceAt(LOCK_ENDS_AT).login(EMAIL, PASSWORD)).isSameAs(ines);
    }

    @Test
    @Requirement("FM-19")
    void successfulLoginResetsTheCount() {
        accountExists();
        LoginService service = serviceAt(LOCKED_AT);
        failLogins(service, 2);

        service.login(EMAIL, PASSWORD);
        failLogins(service, 2);

        assertThat(ines.getFailedLogins()).isEqualTo(2);
        assertThat(service.login(EMAIL, PASSWORD)).isSameAs(ines);
    }

    @Test
    @Requirement("FM-39")
    void bannedAccountIsRefusedEvenWithTheRightPassword() {
        accountExists();
        ines.ban();

        assertThatThrownBy(() -> serviceAt(LOCKED_AT).login(EMAIL, PASSWORD))
                .isInstanceOf(AccountBannedException.class);
    }

    private void accountExists() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(ines));
    }

    private static void failLogins(LoginService service, int times) {
        for (int i = 0; i < times; i++) {
            try {
                service.login(EMAIL, WRONG_PASSWORD);
            } catch (InvalidCredentialsException | AccountLockedException expected) {
                // Each wrong password is refused; the test checks what it leaves behind.
            }
        }
    }

    private LoginService serviceAt(Instant now) {
        return new LoginService(userRepository, ENCODER, LOGIN, Clock.fixed(now, ZoneOffset.UTC));
    }
}