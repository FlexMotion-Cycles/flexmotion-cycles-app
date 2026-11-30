package pt.ua.tqs.flexmotion_cycles.adapters.notification;

import java.io.IOException;
import java.net.ServerSocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import static io.restassured.RestAssured.given;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NotificationFailedException;

/** The SMTP adapter against a real fake mail server (Mailpit), read through its API. */
class SmtpNotificationAdapterIT {

    private static final String MAILPIT_IMAGE = "axllent/mailpit:v1.34";
    private static final int SMTP_PORT = 1025;
    private static final int API_PORT = 8025;
    private static final String FROM = "no-reply@flexmotion.test";
    private static final String EMAIL = "ines@valeclaro.test";
    private static final String NAME = "Inês Moura";
    private static final String LINK = "http://localhost:8000/confirm-email?token=one-time-token";

    private static final GenericContainer<?> MAILPIT =
            new GenericContainer<>(DockerImageName.parse(MAILPIT_IMAGE))
                    .withExposedPorts(SMTP_PORT, API_PORT)
                    .waitingFor(Wait.forHttp("/readyz").forPort(API_PORT));

    @BeforeAll
    static void startMailpit() {
        MAILPIT.start();
    }

    @AfterAll
    static void stopMailpit() {
        MAILPIT.stop();
    }

    @BeforeEach
    void emptyMailbox() {
        mailpit().when().delete("/api/v1/messages").then().statusCode(200);
    }

    @Test
    @Requirement("FM-19")
    void confirmationEmailReachesTheUserWithTheLink() {
        adapterFor(MAILPIT.getHost(), MAILPIT.getMappedPort(SMTP_PORT))
                .sendEmailConfirmation(EMAIL, NAME, LINK);

        JsonPath messages = mailpit().when().get("/api/v1/messages").then()
                .statusCode(200).extract().jsonPath();
        assertThat(messages.getInt("total")).isEqualTo(1);
        assertThat(messages.getString("messages[0].From.Address")).isEqualTo(FROM);
        assertThat(messages.getString("messages[0].To[0].Address")).isEqualTo(EMAIL);
        assertThat(messages.getString("messages[0].Subject"))
                .isEqualTo(SmtpNotificationAdapter.CONFIRMATION_SUBJECT);

        String text = mailpit().when()
                .get("/api/v1/message/{id}", messages.getString("messages[0].ID"))
                .then().statusCode(200).extract().path("Text");
        assertThat(text).contains("Hello " + NAME).contains(LINK);
    }

    @Test
    @Requirement("FM-19")
    void unreachableMailServerFailsTheNotification() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        SmtpNotificationAdapter adapter = adapterFor("localhost", closedPort);

        assertThatThrownBy(() -> adapter.sendEmailConfirmation(EMAIL, NAME, LINK))
                .isInstanceOf(NotificationFailedException.class);
    }

    private static SmtpNotificationAdapter adapterFor(String host, int port) {
        JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
        mailSender.setHost(host);
        mailSender.setPort(port);
        mailSender.setDefaultEncoding("UTF-8");
        return new SmtpNotificationAdapter(mailSender, new SmtpNotificationProperties(FROM));
    }

    private static RequestSpecification mailpit() {
        return given().baseUri("http://" + MAILPIT.getHost())
                .port(MAILPIT.getMappedPort(API_PORT));
    }
}