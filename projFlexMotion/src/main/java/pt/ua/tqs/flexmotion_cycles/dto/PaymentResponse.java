package pt.ua.tqs.flexmotion_cycles.dto;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;

/** A payment as the user sees it: never the gateway reference or the card token. */
public record PaymentResponse(Long id, PaymentType type, BigDecimal amount,
        PaymentStatus status, Instant createdAt) {

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(payment.getId(), payment.getType(), payment.getAmount(),
                payment.getStatus(), payment.getCreatedAt());
    }
}
