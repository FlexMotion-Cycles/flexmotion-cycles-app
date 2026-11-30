package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import static io.restassured.RestAssured.given;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import pt.ua.tqs.flexmotion_cycles.TestAccounts;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("it")
class PaymentMethodApiIT {

    private static final String PAYMENT_METHODS_URL = "/api/payment-methods";
    private static final String USERNAME = TestAccounts.INES;

    private final PaymentRepository paymentRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final int port;
    private final TestAccounts accounts;

    @Autowired
    PaymentMethodApiIT(PaymentRepository paymentRepository,
            PaymentMethodRepository paymentMethodRepository, UserRepository userRepository,
            TokenService tokenService,
            @Value("${local.server.port}") int port) {
        this.paymentRepository = paymentRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.port = port;
        this.accounts = new TestAccounts(userRepository, tokenService);
    }

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        paymentMethodRepository.deleteAll();
    }

    @Test
    @Requirement("FM-32")
    void anApprovedCardIsLinkedAsTheDefaultAndListed() {
        link(FakePaymentAdapter.APPROVED_CARD)
                .statusCode(201)
                .body("last4", equalTo("4242"))
                .body("isDefault", equalTo(true));

        authenticated().when().get(PAYMENT_METHODS_URL).then()
                .statusCode(200)
                .body("$", hasSize(1))
                .body("[0].last4", equalTo("4242"));
        assertThat(paymentMethodRepository.findByUsernameAndDefaultMethodTrue(USERNAME))
                .hasValueSatisfying(card -> assertThat(card.getGatewayToken())
                        .isEqualTo(FakePaymentAdapter.APPROVED_CARD));
    }

    @Test
    @Requirement("FM-32")
    void aCardDeclinedByTheSandboxIsRefusedAndNotStored() {
        link(FakePaymentAdapter.DECLINED_CARD).statusCode(402);

        assertThat(paymentMethodRepository.existsByUsername(USERNAME)).isFalse();
    }

    @Test
    @Requirement("FM-32")
    void aSecondCardDoesNotReplaceTheDefault() {
        link(FakePaymentAdapter.APPROVED_CARD).statusCode(201);

        link(FakePaymentAdapter.FAILING_CHARGES_CARD)
                .statusCode(201)
                .body("last4", equalTo("0341"))
                .body("isDefault", equalTo(false));
    }

    private ValidatableResponse link(String cardToken) {
        return authenticated()
                .contentType(ContentType.JSON)
                .body("{\"cardToken\": \"" + cardToken + "\"}")
                .when().post(PAYMENT_METHODS_URL)
                .then();
    }

    private RequestSpecification authenticated() {
        return given().port(port).auth().oauth2(accounts.tokenOf(USERNAME));
    }
}
