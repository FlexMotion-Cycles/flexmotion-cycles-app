package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.PendingPaymentService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentNotFoundException;

@WebMvcTest(PaymentController.class)
@Import(SecurityConfig.class)
class PaymentControllerTest {

    private static final String PENDING_URL = "/api/payments/pending";
    private static final long PAYMENT_ID = 7L;
    private static final Instant ENDED_AT = Instant.parse("2026-11-22T11:00:01Z");

    private final MockMvc mockMvc;

    @MockitoBean
    private PendingPaymentService pendingPaymentService;

    @Autowired
    PaymentControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-33")
    void listsThePendingPaymentsOfTheAuthenticatedUser() throws Exception {
        when(pendingPaymentService.pendingOf("ines")).thenReturn(List.of(pendingPayment()));

        mockMvc.perform(get(PENDING_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(PAYMENT_ID))
                .andExpect(jsonPath("$[0].type").value("TRIP"))
                .andExpect(jsonPath("$[0].amount").value(0.15))
                .andExpect(jsonPath("$[0].status").value("DECLINED"))
                .andExpect(jsonPath("$[0].gatewayRef").doesNotExist());
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-33")
    void settlingReturnsThePaidPayment() throws Exception {
        Payment payment = pendingPayment();
        payment.markSettled("ch_settle", payment.getPaymentMethod());
        when(pendingPaymentService.settle("ines", PAYMENT_ID)).thenReturn(payment);

        settle()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PAYMENT_ID))
                .andExpect(jsonPath("$.status").value("CAPTURED"))
                .andExpect(jsonPath("$.gatewayRef").doesNotExist());
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-33")
    void aSettlementDeclinedByTheSandboxIsPaymentRequired() throws Exception {
        when(pendingPaymentService.settle("ines", PAYMENT_ID))
                .thenThrow(new PaymentDeclinedException());

        settle().andExpect(status().isPaymentRequired());
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-33")
    void settlingAPaymentThatIsNotPendingIsNotFound() throws Exception {
        when(pendingPaymentService.settle("ines", PAYMENT_ID))
                .thenThrow(new PaymentNotFoundException(PAYMENT_ID));

        settle().andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-33")
    void anotherRoleCannotSettle() throws Exception {
        settle().andExpect(status().isForbidden());

        verifyNoInteractions(pendingPaymentService);
    }

    @Test
    @Requirement("FM-33")
    void settlingWithoutAuthenticationIsRejected() throws Exception {
        settle().andExpect(status().isUnauthorized());

        verifyNoInteractions(pendingPaymentService);
    }

    private ResultActions settle() throws Exception {
        return mockMvc.perform(post("/api/payments/" + PAYMENT_ID + "/settle"));
    }

    /** The 0.15 € left pending by a declined trip payment (BR8, BR16). */
    private static Payment pendingPayment() {
        Station central = Station.conventional("Central", new GeoPoint(40.6405, -8.6538), 10, 10.0);
        Trip trip = new Trip("ines", new Vehicle("EB-01", VehicleType.E_BIKE, central), ENDED_AT);
        PaymentMethod card = new PaymentMethod("ines", "pm_card_visa", "4242");
        Payment payment = new Payment(PaymentType.TRIP, new BigDecimal("0.15"), card, trip,
                ENDED_AT);
        payment.markDeclined();
        ReflectionTestUtils.setField(payment, "id", PAYMENT_ID);
        return payment;
    }
}
