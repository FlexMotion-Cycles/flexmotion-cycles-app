package pt.ua.tqs.flexmotion_cycles;

import java.time.LocalDate;

import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/**
 * Accounts stored for the API tests and the token each one sends (US-01). Build it from the
 * test's beans, or @Import it where the context is not shared with other tests.
 */
public class TestAccounts {

    /** Inês, the persona of the conventional service in the scenarios. */
    public static final String INES = "ines@valeclaro.test";

    private static final String NAME = "Test user";
    /** These accounts never log in with a password: their token is issued directly. */
    private static final String UNUSED_PASSWORD_HASH = "not-a-password-hash";
    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1995, 3, 14);

    private final UserRepository userRepository;
    private final TokenService tokenService;

    public TestAccounts(UserRepository userRepository, TokenService tokenService) {
        this.userRepository = userRepository;
        this.tokenService = tokenService;
    }

    /**
     * The END_USER account with this email and a verified email (BR2), created when missing
     * (tests share the database).
     */
    public User endUser(String email) {
        return userRepository.findByEmail(email).orElseGet(() -> {
            User user = new User(NAME, email, UNUSED_PASSWORD_HASH, ADULT_BIRTH_DATE);
            user.confirmEmail();
            return userRepository.save(user);
        });
    }

    /** The account with this email and role (staff roles are given by the admin, US-02). */
    public User withRole(String email, Role role) {
        User user = endUser(email);
        if (user.getRole() == role) {
            return user;
        }
        user.changeRole(role);
        return userRepository.save(user);
    }

    /** A valid access token of the END_USER account with this email, as the login returns. */
    public String tokenOf(String email) {
        return tokenService.issue(endUser(email)).value();
    }
}