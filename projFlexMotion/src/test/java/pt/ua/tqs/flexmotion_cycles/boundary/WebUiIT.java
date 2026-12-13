package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.hamcrest.Matchers.containsString;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;

/** Web UI served by the running application to an anonymous browser (no credentials). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class WebUiIT {

    private final int port;

    @Autowired
    WebUiIT(@Value("${local.server.port}") int port) {
        this.port = port;
    }

    @Test
    void findAnEbikePageOpensWithoutLogin() {
        given().port(port)
                .when().get("/stations")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("Find an e-bike"));
    }

    @Test
    @Requirement("FM-19")
    void signUpAndEmailConfirmationPagesOpenWithoutLogin() {
        given().port(port)
                .when().get("/signup")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("Create an account"));
        given().port(port)
                .when().get("/confirm-email?token=one-time-token")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("Confirm my email"));
    }

    @Test
    void designSystemFilesArePublic() {
        given().port(port)
                .when().get("/css/tokens.css")
                .then().statusCode(200)
                .contentType(containsString("text/css"));
        given().port(port)
                .when().get("/js/core/api.js")
                .then().statusCode(200)
                .contentType(containsString("javascript"));
    }

    @Test
    void missingStaticFileIsNotFoundInsteadOfUnauthorized() {
        given().port(port)
                .when().get("/css/missing.css")
                .then().statusCode(404);
    }

    @Test
    @Requirement("FM-31")
    void dashboardPageAndItsFilesOpenWithoutLogin() {
        given().port(port)
                .when().get("/dashboard")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("My dashboard"));
        given().port(port)
                .when().get("/js/pages/dashboard.js")
                .then().statusCode(200)
                .contentType(containsString("javascript"));
        given().port(port)
                .when().get("/css/pages/dashboard.css")
                .then().statusCode(200)
                .contentType(containsString("text/css"));
    }

    @Test
    @Requirement("FM-34")
    void accessiblePageAndItsFilesOpenWithoutLogin() {
        given().port(port)
                .when().get("/accessible")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("Book an accessible vehicle"));
        given().port(port)
                .when().get("/js/pages/accessible.js")
                .then().statusCode(200)
                .contentType(containsString("javascript"));
        given().port(port)
                .when().get("/css/pages/accessible.css")
                .then().statusCode(200)
                .contentType(containsString("text/css"));
    }

    @Test
    @Requirement("FM-23")
    void operatorPageAndItsFilesOpenWithoutLogin() {
        given().port(port)
                .when().get("/operator")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("Operator dashboard"));
        given().port(port)
                .when().get("/js/pages/operator.js")
                .then().statusCode(200)
                .contentType(containsString("javascript"));
        given().port(port)
                .when().get("/css/pages/operator.css")
                .then().statusCode(200)
                .contentType(containsString("text/css"));
    }

    @Test
    @Requirement("FM-36")
    void hubPageAndItsFilesOpenWithoutLogin() {
        given().port(port)
                .when().get("/hub")
                .then().statusCode(200)
                .contentType(ContentType.HTML)
                .body(containsString("Hub agenda"));
        given().port(port)
                .when().get("/js/pages/hub.js")
                .then().statusCode(200)
                .contentType(containsString("javascript"));
        given().port(port)
                .when().get("/css/pages/hub.css")
                .then().statusCode(200)
                .contentType(containsString("text/css"));
    }
}
