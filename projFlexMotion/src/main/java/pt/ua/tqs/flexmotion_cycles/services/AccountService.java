package pt.ua.tqs.flexmotion_cycles.services;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Base64;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.SignUpProperties;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.ports.NotificationPort;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailAlreadyRegisteredException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailNotVerifiedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidConfirmationLinkException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UnderageException;

/** Sign-up and email confirmation (US-01, BR1, BR2). */
@Service
public class AccountService {

    /** 256 random bits: the link cannot be guessed. */
    private static final int TOKEN_BYTES = 32;
    private static final String TOKEN_PARAMETER = "?token=";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final NotificationPort notificationPort;
    private final SignUpProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AccountService(UserRepository userRepository, PasswordEncoder passwordEncoder,
            NotificationPort notificationPort, SignUpProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.notificationPort = notificationPort;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Creates an END_USER account with an unverified email, stores only the password hash and
     * sends the confirmation link. If the email cannot be sent, nothing is saved.
     *
     * @throws UnderageException if the user is under the minimum age today (BR1)
     * @throws EmailAlreadyRegisteredException if another account has this email
     */
    @Transactional
    public User register(String name, String email, LocalDate birthDate, String password) {
        LocalDate today = LocalDate.now(clock);
        // Turning 18 today is accepted; turning 18 tomorrow is refused (BR1).
        if (birthDate.plusYears(properties.minimumAge()).isAfter(today)) {
            throw new UnderageException(properties.minimumAge());
        }
        String normalizedEmail = User.normalizeEmail(email);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyRegisteredException();
        }
        User user = new User(name.strip(), normalizedEmail, passwordEncoder.encode(password),
                birthDate);
        String token = newToken();
        user.awaitEmailConfirmation(token);
        User saved = userRepository.save(user);
        notificationPort.sendEmailConfirmation(saved.getEmail(), saved.getName(),
                properties.confirmationUrl() + TOKEN_PARAMETER + token);
        return saved;
    }

    /**
     * BR2: verifies the email of the account that owns the token. The token is removed, so a
     * second use of the same link is refused.
     *
     * @throws InvalidConfirmationLinkException if no account waits for this token
     */
    @Transactional
    public User confirmEmail(String token) {
        User user = userRepository.findByEmailConfirmationToken(token)
                .orElseThrow(InvalidConfirmationLinkException::new);
        user.confirmEmail();
        return user;
    }

    /**
     * BR2: reserving and starting a trip need a verified email. An unknown account is refused
     * the same way.
     *
     * @throws EmailNotVerifiedException if the email is not verified
     */
    @Transactional(readOnly = true)
    public void requireVerifiedEmail(String email) {
        boolean verified = userRepository.findByEmail(email)
                .map(User::isEmailVerified)
                .orElse(false);
        if (!verified) {
            throw new EmailNotVerifiedException();
        }
    }

    @Transactional(readOnly = true)
    public void requireNotBanned(String email) {
        if (userRepository.findByEmail(email).map(User::isBanned).orElse(false)) {
            throw new AccountBannedException();
        }
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}