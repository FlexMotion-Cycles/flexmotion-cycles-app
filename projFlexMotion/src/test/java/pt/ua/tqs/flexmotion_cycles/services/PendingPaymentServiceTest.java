package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;

@ExtendWith(MockitoExtension.class)
class PendingPaymentServiceTest {

    private static final String USERNAME = "ines";

    @Mock
    private PaymentRepository paymentRepository;

    private PendingPaymentService service;

    @BeforeEach
    void setUp() {
        service = new PendingPaymentService(paymentRepository);
    }

    @Test
    @Requirement("FM-33")
    void aUserWithAPendingPaymentIsRefused() {
        when(paymentRepository.existsByStatusAndPaymentMethodUsername(PaymentStatus.DECLINED,
                USERNAME)).thenReturn(true);

        assertThatThrownBy(() -> service.requireNoPendingPayment(USERNAME))
                .isInstanceOf(PendingPaymentException.class);
    }

    @Test
    @Requirement("FM-33")
    void aUserWithoutPendingPaymentsIsAllowed() {
        when(paymentRepository.existsByStatusAndPaymentMethodUsername(PaymentStatus.DECLINED,
                USERNAME)).thenReturn(false);

        assertThatCode(() -> service.requireNoPendingPayment(USERNAME)).doesNotThrowAnyException();
    }
}
