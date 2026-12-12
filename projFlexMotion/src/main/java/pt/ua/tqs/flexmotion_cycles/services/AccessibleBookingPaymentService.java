package pt.ua.tqs.flexmotion_cycles.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;

/**
 * Payment of an accessible booking: its fixed price is charged when it is booked (BR20) and
 * given back if the booking is cancelled because its vehicle became unavailable (BR23).
 */
@Service
public class AccessibleBookingPaymentService {

    private static final Logger log =
            LoggerFactory.getLogger(AccessibleBookingPaymentService.class);

    private final PaymentPort paymentPort;
    private final GatewayCompensation compensation;
    private final PaymentRepository paymentRepository;
    private final DepositService depositService;
    private final TransactionTemplate newTransaction;

    // Payment adapters are mutually exclusive (@ConditionalOnProperty): only one bean exists.
    @SuppressWarnings("java:S9352")
    public AccessibleBookingPaymentService(PaymentPort paymentPort,
            GatewayCompensation compensation, PaymentRepository paymentRepository,
            DepositService depositService, PlatformTransactionManager transactionManager) {
        this.paymentPort = paymentPort;
        this.compensation = compensation;
        this.paymentRepository = paymentRepository;
        this.depositService = depositService;
        this.newTransaction = new TransactionTemplate(transactionManager,
                new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_REQUIRES_NEW));
    }

    /** BR2: booking needs a linked card, which is the card that pays the price. */
    public PaymentMethod requireCard(String username) {
        return depositService.requireDefaultCard(username);
    }

    /**
     * Charges the booking's price to the card. Declined: throws, so the booking is rolled back
     * and no DECLINED payment is kept as owed (BR8). If the booking rolls back after an
     * approved charge, the charge is refunded.
     */
    public Payment chargePrice(AccessibleBooking booking, PaymentMethod card) {
        Payment payment = new Payment(PaymentType.ACCESSIBLE_BOOKING, booking.getPrice(), card,
                booking, booking.getCreatedAt());
        PaymentResult result = paymentPort.charge(card.getGatewayToken(), payment.getAmount());
        if (!result.approved()) {
            throw new PaymentDeclinedException();
        }
        payment.markCaptured(result.gatewayRef());
        compensation.refundIfRolledBack(result.gatewayRef(), payment.getAmount());
        return paymentRepository.save(payment);
    }

    /**
     * BR23: everything paid for a cancelled booking is given back. The refund runs only after
     * the cancellation is committed, in its own transaction. If the gateway declines or fails,
     * the payment stays CAPTURED (refund pending) and the cancellation still stands.
     */
    public void refundAfterCommit(AccessibleBooking booking) {
        paymentRepository.findByAccessibleBookingAndType(booking, PaymentType.ACCESSIBLE_BOOKING)
                .map(Payment::getId)
                .ifPresent(paymentId -> compensation.afterCommit(() -> refund(paymentId)));
    }

    private void refund(Long paymentId) {
        try {
            newTransaction.executeWithoutResult(status -> {
                Payment payment = paymentRepository.findById(paymentId).orElseThrow();
                PaymentResult result = paymentPort.refund(payment.getGatewayRef(),
                        payment.getAmount());
                if (result.approved()) {
                    payment.markRefunded();
                    paymentRepository.save(payment);
                } else {
                    log.warn("Refund of payment {} was declined; it stays CAPTURED", paymentId);
                }
            });
        } catch (RuntimeException e) {
            log.error("Refund of payment {} failed; it stays CAPTURED", paymentId, e);
        }
    }
}
