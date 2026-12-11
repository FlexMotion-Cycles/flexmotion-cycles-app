package pt.ua.tqs.flexmotion_cycles.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

class UserTest {

    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1995, 3, 14);
    private static final int MAX_FAILED_ATTEMPTS = 3;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final Instant LOCKED_AT = Instant.parse("2026-11-30T10:00:00Z");
    private static final String CONFIRMATION_TOKEN = "confirmation-token";

    @Test
    @Requirement("FM-20")
    void newAccountStartsAsEndUser() {
        User user = new User("Rui", "rui@valeclaro.test", "hashed-password", ADULT_BIRTH_DATE);

        assertThat(user.getRole()).isEqualTo(Role.END_USER);
    }

    @Test
    @Requirement("FM-20")
    void platformHasExactlyTheFourRolesOfTheStory() {
        assertThat(Role.values()).containsExactlyInAnyOrder(
                Role.END_USER, Role.OPERATOR, Role.CLIENT_MANAGER, Role.ADMIN);
    }

    @Test
    @Requirement("FM-19")
    void twoFailedLoginsDoNotLockTheAccount() {
        User user = newUser();

        failLogins(user, MAX_FAILED_ATTEMPTS - 1);

        assertThat(user.getFailedLogins()).isEqualTo(2);
        assertThat(user.isLockedAt(LOCKED_AT)).isFalse();
    }

    @Test
    @Requirement("FM-19")
    void thirdFailedLoginLocksTheAccountForFifteenMinutes() {
        User user = newUser();

        failLogins(user, MAX_FAILED_ATTEMPTS);

        assertThat(user.getLockedUntil()).isEqualTo(LOCKED_AT.plus(LOCK_DURATION));
        assertThat(user.getFailedLogins()).isZero();
    }

    @Test
    @Requirement("FM-19")
    void accountIsStillLockedAtFourteenMinutesFiftyNine() {
        User user = newUser();
        failLogins(user, MAX_FAILED_ATTEMPTS);

        assertThat(user.isLockedAt(LOCKED_AT.plus(Duration.ofMinutes(14).plusSeconds(59))))
                .isTrue();
    }

    @Test
    @Requirement("FM-19")
    void accountIsUnlockedAtFifteenMinutes() {
        User user = newUser();
        failLogins(user, MAX_FAILED_ATTEMPTS);

        assertThat(user.isLockedAt(LOCKED_AT.plus(LOCK_DURATION))).isFalse();
    }

    @Test
    @Requirement("FM-19")
    void successfulLoginResetsTheFailedCount() {
        User user = newUser();
        failLogins(user, MAX_FAILED_ATTEMPTS - 1);

        user.registerSuccessfulLogin();
        failLogins(user, MAX_FAILED_ATTEMPTS - 1);

        assertThat(user.getFailedLogins()).isEqualTo(2);
        assertThat(user.isLockedAt(LOCKED_AT)).isFalse();
    }

    @Test
    @Requirement("FM-19")
    void newAccountWaitsForItsEmailConfirmation() {
        User user = newUser();

        user.awaitEmailConfirmation(CONFIRMATION_TOKEN);

        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.getEmailConfirmationToken()).isEqualTo(CONFIRMATION_TOKEN);
    }

    @Test
    @Requirement("FM-19")
    void confirmingTheEmailVerifiesItAndUsesTheTokenUp() {
        User user = newUser();
        user.awaitEmailConfirmation(CONFIRMATION_TOKEN);

        user.confirmEmail();

        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getEmailConfirmationToken()).isNull();
    }

    @Test
    @Requirement("FM-39")
    void banningTheAccountMarksItAsBanned() {
        User user = newUser();

        user.ban();

        assertThat(user.isBanned()).isTrue();
        assertThat(user.getStatus()).isEqualTo(AccountStatus.BANNED);
    }

    @Test
    @Requirement("FM-19")
    void emailIsNormalizedTrimmedAndInLowerCase() {
        assertThat(User.normalizeEmail("  Ines@ValeClaro.TEST ")).isEqualTo("ines@valeclaro.test");
    }

    private static User newUser() {
        return new User("Ines", "ines@valeclaro.test", "hashed-password", ADULT_BIRTH_DATE);
    }

    private static void failLogins(User user, int times) {
        for (int i = 0; i < times; i++) {
            user.registerFailedLogin(LOCKED_AT, MAX_FAILED_ATTEMPTS, LOCK_DURATION);
        }
    }
}