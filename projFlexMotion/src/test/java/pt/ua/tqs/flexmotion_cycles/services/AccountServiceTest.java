package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.Mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SignUpProperties;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.ports.NotificationPort;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailAlreadyRegisteredException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailNotVerifiedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidConfirmationLinkException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NotificationFailedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UnderageException;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    /** Lowest BCrypt cost: keeps the unit tests fast. */
    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder(4);
    private static final Instant REGISTRATION_TIME = Instant.parse("2026-11-30T10:00:00Z");
    private static final String CONFIRMATION_URL = "http://localhost:8000/confirm-email";
    private static final SignUpProperties SIGN_UP = new SignUpProperties(18, CONFIRMATION_URL);
    private static final String NAME = "Inês Moura";
    private static final String EMAIL = "ines@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final LocalDate TURNS_18_TODAY = LocalDate.of(2008, 11, 30);
    private static final LocalDate TURNS_18_TOMORROW = LocalDate.of(2008, 12, 1);
    private static final String TOKEN = "one-time-token";

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationPort notificationPort;

    private AccountService service;

    @BeforeEach
    void setUp() {
        service = new AccountService(userRepository, ENCODER, notificationPort, SIGN_UP,
                Clock.fixed(REGISTRATION_TIME, ZoneOffset.UTC));
    }

    @Test
    @Requirement("FM-19")
    void userTurningEighteenTodayIsAccepted() {
        savedUsersAreReturned();

        User user = service.register(NAME, EMAIL, TURNS_18_TODAY, PASSWORD);

        assertThat(user.getEmail()).isEqualTo(EMAIL);
        assertThat(user.getRole()).isEqualTo(Role.END_USER);
        assertThat(user.isEmailVerified()).isFalse();
    }

    @Test
    @Requirement("FM-19")
    void userTurningEighteenTomorrowIsRefused() {
        assertThatThrownBy(() -> service.register(NAME, EMAIL, TURNS_18_TOMORROW, PASSWORD))
                .isInstanceOf(UnderageException.class)
                .hasMessageContaining("18");
        verify(userRepository, never()).save(any());
        verify(notificationPort, never()).sendEmailConfirmation(any(), any(), any());
    }

    @Test
    @Requirement("FM-19")
    void emailAlreadyRegisteredIsRefused() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> service.register(NAME, "  Ines@ValeClaro.TEST ",
                TURNS_18_TODAY, PASSWORD))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-19")
    void passwordIsStoredOnlyAsAHash() {
        savedUsersAreReturned();

        User user = service.register(NAME, EMAIL, TURNS_18_TODAY, PASSWORD);

        assertThat(user.getPasswordHash()).isNotEqualTo(PASSWORD);
        assertThat(ENCODER.matches(PASSWORD, user.getPasswordHash())).isTrue();
    }

    @Test
    @Requirement("FM-19")
    void confirmationLinkWithTheAccountTokenIsSentToTheUser() {
        savedUsersAreReturned();

        User user = service.register(NAME, EMAIL, TURNS_18_TODAY, PASSWORD);

        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(notificationPort).sendEmailConfirmation(eq(EMAIL), eq(NAME), link.capture());
        assertThat(user.getEmailConfirmationToken()).isNotBlank();
        assertThat(link.getValue())
                .isEqualTo(CONFIRMATION_URL + "?token=" + user.getEmailConfirmationToken());
    }

    @Test
    @Requirement("FM-19")
    void everyAccountGetsADifferentToken() {
        savedUsersAreReturned();

        User first = service.register(NAME, EMAIL, TURNS_18_TODAY, PASSWORD);
        User second = service.register(NAME, "rui@valeclaro.test", TURNS_18_TODAY, PASSWORD);

        assertThat(first.getEmailConfirmationToken())
                .isNotEqualTo(second.getEmailConfirmationToken());
    }

    @Test
    @Requirement("FM-19")
    void signUpFailsWhenTheEmailCannotBeSent() {
        savedUsersAreReturned();
        doThrow(new NotificationFailedException("mail server down", null))
                .when(notificationPort).sendEmailConfirmation(anyString(), anyString(), anyString());

        assertThatThrownBy(() -> service.register(NAME, EMAIL, TURNS_18_TODAY, PASSWORD))
                .isInstanceOf(NotificationFailedException.class);
    }

    @Test
    @Requirement("FM-19")
    void confirmationLinkVerifiesTheEmail() {
        User user = awaitingConfirmation();

        service.confirmEmail(TOKEN);

        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    @Requirement("FM-19")
    void confirmationLinkWorksOnlyOnce() {
        User user = awaitingConfirmation();
        service.confirmEmail(TOKEN);
        // The token was removed from the account, so the repository no longer finds it.
        when(userRepository.findByEmailConfirmationToken(TOKEN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirmEmail(TOKEN))
                .isInstanceOf(InvalidConfirmationLinkException.class);
        assertThat(user.getEmailConfirmationToken()).isNull();
    }

    @Test
    @Requirement("FM-19")
    void unknownConfirmationLinkIsRefused() {
        when(userRepository.findByEmailConfirmationToken("forged")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirmEmail("forged"))
                .isInstanceOf(InvalidConfirmationLinkException.class);
    }

    @Test
    @Requirement("FM-19")
    void unverifiedEmailCannotRide() {
        awaitingConfirmationByEmail();

        assertThatThrownBy(() -> service.requireVerifiedEmail(EMAIL))
                .isInstanceOf(EmailNotVerifiedException.class);
    }

    @Test
    @Requirement("FM-19")
    void verifiedEmailCanRide() {
        User user = awaitingConfirmationByEmail();
        user.confirmEmail();

        assertThatCode(() -> service.requireVerifiedEmail(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    @Requirement("FM-19")
    void unknownAccountCannotRide() {
        when(userRepository.findByEmail("nobody@valeclaro.test")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireVerifiedEmail("nobody@valeclaro.test"))
                .isInstanceOf(EmailNotVerifiedException.class);
    }

    @Test
    @Requirement("FM-39")
    void bannedAccountCannotRide() {
        awaitingConfirmationByEmail().ban();

        assertThatThrownBy(() -> service.requireNotBanned(EMAIL))
                .isInstanceOf(AccountBannedException.class);
    }

    @Test
    @Requirement("FM-39")
    void activeAccountIsNotRefusedAsBanned() {
        awaitingConfirmationByEmail();

        assertThatCode(() -> service.requireNotBanned(EMAIL)).doesNotThrowAnyException();
    }

    private void savedUsersAreReturned() {
        when(userRepository.save(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private User awaitingConfirmation() {
        User user = new User(NAME, EMAIL, ENCODER.encode(PASSWORD), TURNS_18_TODAY);
        user.awaitEmailConfirmation(TOKEN);
        when(userRepository.findByEmailConfirmationToken(TOKEN)).thenReturn(Optional.of(user));
        return user;
    }

    private User awaitingConfirmationByEmail() {
        User user = new User(NAME, EMAIL, ENCODER.encode(PASSWORD), TURNS_18_TODAY);
        user.awaitEmailConfirmation(TOKEN);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        return user;
    }
}