package pt.ua.tqs.flexmotion_cycles.data;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.User;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class UserRepositoryIT {

    private static final LocalDate ADULT_BIRTH_DATE = LocalDate.of(1995, 3, 14);
    private static final String INES_EMAIL = "ines@valeclaro.test";
    private static final String CONFIRMATION_TOKEN = "one-time-token";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @Requirement("FM-20")
    void newAccountIsStoredAsEndUser() {
        User saved = userRepository.save(newUser(INES_EMAIL));
        entityManager.flush();
        entityManager.clear();

        User found = userRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getRole()).isEqualTo(Role.END_USER);
        assertThat(found.getEmail()).isEqualTo(INES_EMAIL);
    }

    @Test
    @Requirement("FM-20")
    void findsAccountByEmail() {
        userRepository.save(newUser(INES_EMAIL));
        entityManager.flush();
        entityManager.clear();

        assertThat(userRepository.findByEmail(INES_EMAIL))
                .get()
                .extracting(User::getEmail)
                .isEqualTo(INES_EMAIL);
    }

    @Test
    @Requirement("FM-20")
    void unknownEmailFindsNoAccount() {
        assertThat(userRepository.findByEmail("nobody@valeclaro.test")).isEmpty();
    }

    @Test
    @Requirement("FM-20")
    void rejectsSecondAccountWithSameEmail() {
        userRepository.saveAndFlush(newUser(INES_EMAIL));

        assertThatThrownBy(() -> userRepository.saveAndFlush(newUser(INES_EMAIL)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Requirement("FM-19")
    void findsAccountByItsConfirmationToken() {
        User ines = newUser(INES_EMAIL);
        ines.awaitEmailConfirmation(CONFIRMATION_TOKEN);
        userRepository.save(ines);
        entityManager.flush();
        entityManager.clear();

        assertThat(userRepository.findByEmailConfirmationToken(CONFIRMATION_TOKEN))
                .get()
                .extracting(User::getEmail)
                .isEqualTo(INES_EMAIL);
    }

    @Test
    @Requirement("FM-19")
    void usedConfirmationTokenFindsNoAccount() {
        User ines = newUser(INES_EMAIL);
        ines.awaitEmailConfirmation(CONFIRMATION_TOKEN);
        ines.confirmEmail();
        userRepository.save(ines);
        entityManager.flush();
        entityManager.clear();

        assertThat(userRepository.findByEmailConfirmationToken(CONFIRMATION_TOKEN)).isEmpty();
    }

    @Test
    @Requirement("FM-19")
    void tellsWhetherAnEmailIsRegistered() {
        userRepository.saveAndFlush(newUser(INES_EMAIL));

        assertThat(userRepository.existsByEmail(INES_EMAIL)).isTrue();
        assertThat(userRepository.existsByEmail("nobody@valeclaro.test")).isFalse();
    }

    /** Other tests may have left accounts: only the ones saved here are checked. */
    @Test
    @Requirement("FM-38")
    void findsTheAccountsOfARoleByName() {
        List<String> emails = List.of("ze.list@valeclaro.test", "ana.list@valeclaro.test",
                "carla.list@valeclaro.test");
        userRepository.save(withRole("Zé", emails.get(0), Role.OPERATOR));
        userRepository.save(withRole("Ana", emails.get(1), Role.OPERATOR));
        userRepository.save(withRole("Carla", emails.get(2), Role.END_USER));
        entityManager.flush();
        entityManager.clear();

        assertThat(userRepository.findByRoleOrderByNameAscEmailAsc(Role.OPERATOR))
                .extracting(User::getEmail)
                .filteredOn(emails::contains)
                .containsExactly("ana.list@valeclaro.test", "ze.list@valeclaro.test");
    }

    @Test
    @Requirement("FM-20")
    void findsEveryAccountByName() {
        List<String> emails = List.of("zara.all@valeclaro.test", "abel.all@valeclaro.test");
        userRepository.save(withRole("Zara", emails.get(0), Role.CLIENT_MANAGER));
        userRepository.save(withRole("Abel", emails.get(1), Role.END_USER));
        entityManager.flush();
        entityManager.clear();

        assertThat(userRepository.findAllByOrderByNameAscEmailAsc())
                .extracting(User::getEmail)
                .filteredOn(emails::contains)
                .containsExactly("abel.all@valeclaro.test", "zara.all@valeclaro.test");
    }

    private static User withRole(String name, String email, Role role) {
        User user = new User(name, email, "hashed-password", ADULT_BIRTH_DATE);
        user.changeRole(role);
        return user;
    }

    private static User newUser(String email) {
        return new User("Ines", email, "hashed-password", ADULT_BIRTH_DATE);
    }
}