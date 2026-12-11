package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.LoginProperties;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountLockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidCredentialsException;

/** Login with email and password, and the account lock after failed attempts (US-01, BR3). */
@Service
public class LoginService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final LoginProperties properties;
    private final Clock clock;

    public LoginService(UserRepository userRepository, PasswordEncoder passwordEncoder,
            LoginProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Returns the account when the password matches and the account is not locked. A wrong
     * password counts as a failed attempt and the last allowed one locks the account (BR3); a
     * successful login resets the count. The count is saved even though an exception is thrown.
     *
     * @throws InvalidCredentialsException if the email is unknown or the password is wrong
     * @throws AccountLockedException if the account is locked, or this attempt locked it
     */
    @Transactional(noRollbackFor = {InvalidCredentialsException.class,
            AccountLockedException.class})
    public User login(String email, String password) {
        User user = userRepository.findByEmail(User.normalizeEmail(email))
                .orElseThrow(InvalidCredentialsException::new);
        Instant now = clock.instant();
        if (user.isLockedAt(now)) {
            throw new AccountLockedException(user.getLockedUntil());
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            user.registerFailedLogin(now, properties.maxFailedAttempts(),
                    properties.lockDuration());
            if (user.isLockedAt(now)) {
                throw new AccountLockedException(user.getLockedUntil());
            }
            throw new InvalidCredentialsException();
        }
        if (user.isBanned()) {
            throw new AccountBannedException();
        }
        user.registerSuccessfulLogin();
        return user;
    }
}