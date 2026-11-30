package pt.ua.tqs.flexmotion_cycles.acceptance;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.adapters.notification.FakeNotificationAdapter;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;

/**
 * Steps for sign_up_and_log_in.feature (FM-19): sign-up, confirmation and login go through the
 * REST API; the confirmation email is read from the fake mail server.
 */
public class SignUpAndLogInSteps {

    private static final String EMAIL = TestAccounts.INES;
    private static final String NAME = "Inês Moura";
    private static final String PASSWORD = "correct-horse";
    private static final String WRONG_PASSWORD = "wrong-horse";
    private static final String ADULT_BIRTH_DATE = "1995-03-14";
    private static final String TOKEN_PARAMETER = "token=";

    private final FakeNotificationAdapter notifications;
    private final UserRepository userRepository;
    private final int port;

    private Response signUpResponse;
    private Response confirmationResponse;
    private Response loginResponse;

    public SignUpAndLogInSteps(FakeNotificationAdapter notifications,
            UserRepository userRepository, @Value("${local.server.port}") int port) {
        this.notifications = notifications;
        this.userRepository = userRepository;
        this.port = port;
    }

    @When("Inês signs up born on {string}")
    public void inesSignsUpBornOn(String birthDate) {
        signUpResponse = signUp(birthDate, PASSWORD);
    }

    @When("Inês signs up with the password {string}")
    public void inesSignsUpWithThePassword(String password) {
        signUpResponse = signUp(ADULT_BIRTH_DATE, password);
    }

    @Given("Inês signed up born on {string}")
    public void inesSignedUpBornOn(String birthDate) {
        inesSignsUpBornOn(birthDate);
        assertThat(signUpResponse.statusCode()).isEqualTo(HttpStatus.CREATED.value());
    }

    @Then("her account is created with an unverified email")
    public void herAccountIsCreatedWithAnUnverifiedEmail() {
        assertThat(signUpResponse.statusCode()).isEqualTo(HttpStatus.CREATED.value());
        assertThat(signUpResponse.jsonPath().getString("email")).isEqualTo(EMAIL);
        assertThat(signUpResponse.jsonPath().getBoolean("emailVerified")).isFalse();
    }

    @Then("a confirmation email is sent to Inês")
    public void aConfirmationEmailIsSentToInes() {
        assertThat(notifications.lastConfirmationLinkFor(EMAIL)).isPresent();
    }

    @Then("the sign-up is refused")
    public void theSignUpIsRefused() {
        assertThat(signUpResponse.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Then("the sign-up is refused because the email is already registered")
    public void theSignUpIsRefusedBecauseTheEmailIsAlreadyRegistered() {
        assertThat(signUpResponse.statusCode()).isEqualTo(HttpStatus.CONFLICT.value());
    }

    @Then("no confirmation email is sent")
    public void noConfirmationEmailIsSent() {
        assertThat(notifications.emailConfirmations()).isEmpty();
    }

    @When("Inês opens the confirmation link")
    public void inesOpensTheConfirmationLink() {
        String link = notifications.lastConfirmationLinkFor(EMAIL).orElseThrow();
        String token = link.substring(link.indexOf(TOKEN_PARAMETER) + TOKEN_PARAMETER.length());
        confirmationResponse = given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("token", token))
                .when().post("/api/auth/confirm-email");
    }

    @Then("the confirmation link is refused")
    public void theConfirmationLinkIsRefused() {
        assertThat(confirmationResponse.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    }

    @Then("her email is verified")
    public void herEmailIsVerified() {
        assertThat(userRepository.findByEmail(EMAIL).orElseThrow().isEmailVerified()).isTrue();
    }

    @Given("Inês entered a wrong password {int} times")
    public void inesEnteredAWrongPassword(int times) {
        for (int i = 0; i < times; i++) {
            inesLogsInWithAWrongPassword();
        }
    }

    @When("Inês logs in with a wrong password")
    public void inesLogsInWithAWrongPassword() {
        loginResponse = logIn(WRONG_PASSWORD);
    }

    @When("Inês logs in with her password")
    public void inesLogsInWithHerPassword() {
        loginResponse = logIn(PASSWORD);
    }

    @Then("the login succeeds")
    public void theLoginSucceeds() {
        assertThat(loginResponse.statusCode()).isEqualTo(HttpStatus.OK.value());
        assertThat(loginResponse.jsonPath().getString("token")).isNotBlank();
    }

    @Then("the login is refused because the account is locked")
    public void theLoginIsRefusedBecauseTheAccountIsLocked() {
        assertThat(loginResponse.statusCode()).isEqualTo(HttpStatus.LOCKED.value());
    }

    @Then("the login is refused because the password is wrong")
    public void theLoginIsRefusedBecauseThePasswordIsWrong() {
        assertThat(loginResponse.statusCode()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    private Response signUp(String birthDate, String password) {
        return given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("name", NAME, "email", EMAIL, "birthDate", birthDate,
                        "password", password))
                .when().post("/api/auth/signup");
    }

    private Response logIn(String password) {
        return given().port(port)
                .contentType(ContentType.JSON)
                .body(Map.of("email", EMAIL, "password", password))
                .when().post("/api/auth/login");
    }
}