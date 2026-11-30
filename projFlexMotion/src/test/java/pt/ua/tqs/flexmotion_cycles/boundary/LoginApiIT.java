package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.User;

/** Login through the real API, password hash and database (US-01, BR3). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class LoginApiIT {

    private static final String LOGIN_URL = "/api/auth/login";
    private static final String EMAIL = "login-it@valeclaro.test";
    private static final String PASSWORD = "correct-horse";
    private static final String WRONG_PASSWORD = "wrong-horse";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final int port;

    @Autowired
    LoginApiIT(UserRepository userRepository, PasswordEncoder passwordEncoder,
            @Value("${local.server.port}") int port) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.port = port;
    }

    /** The database is shared with other ITs: only this test's account is replaced. */
    @BeforeEach
    void setUp() {
        userRepository.findByEmail(EMAIL).ifPresent(userRepository::delete);
        userRepository.save(new User("Login IT", EMAIL, passwordEncoder.encode(PASSWORD),
                LocalDate.of(1995, 3, 14)));
    }

    @Test
    @Requirement("FM-19")
    void passwordIsStoredHashed() {
        String hash = userRepository.findByEmail(EMAIL).orElseThrow().getPasswordHash();

        assertThat(hash).isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
    }

    @Test
    @Requirement("FM-19")
    void tokenFromTheLoginOpensTheProtectedApi() {
        String token = login(PASSWORD)
                .statusCode(200)
                .body("tokenType", equalTo("Bearer"))
                .body("expiresAt", notNullValue())
                .body("user.email", equalTo(EMAIL))
                .extract().path("token");

        given().port(port).auth().oauth2(token)
                .when().get("/api/stations")
                .then().statusCode(200);
    }

    @Test
    @Requirement("FM-19")
    void protectedApiWithoutAValidTokenIsUnauthorized() {
        given().port(port).when().get("/api/stations").then().statusCode(401);
        given().port(port).auth().oauth2("not-a-jwt")
                .when().get("/api/stations")
                .then().statusCode(401);
    }

    @Test
    @Requirement("FM-19")
    void thirdWrongPasswordLocksTheAccountEvenForTheRightPassword() {
        login(WRONG_PASSWORD).statusCode(401);
        login(WRONG_PASSWORD).statusCode(401);
        login(WRONG_PASSWORD).statusCode(423).body("lockedUntil", notNullValue());

        login(PASSWORD).statusCode(423);
    }

    private ValidatableResponse login(String password) {
        return given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("email", EMAIL, "password", password))
                .when().post(LOGIN_URL)
                .then();
    }
}