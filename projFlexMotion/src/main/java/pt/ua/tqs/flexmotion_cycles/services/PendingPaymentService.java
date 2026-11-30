package pt.ua.tqs.flexmotion_cycles.services;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;

/** Payments the user still owes (BR8): any DECLINED payment, of a trip or a reservation fee. */
@Service
public class PendingPaymentService {

    private final PaymentRepository paymentRepository;
    private final DepositService depositService;
    private final PaymentPort paymentPort;
    private final GatewayCompensation compensation;

    public PendingPaymentService(PaymentRepository paymentRepository,
            DepositService depositService, PaymentPort paymentPort,
            GatewayCompensation compensation) {
        this.paymentRepository = paymentRepository;
        this.depositService = depositService;
        this.paymentPort = paymentPort;
        this.compensation = compensation;
    }

    /** BR8: new trips and reservations are refused while a payment is pending. */
    public void requireNoPendingPayment(String username) {
        if (paymentRepository.existsByStatusAndPaymentMethodUsername(PaymentStatus.DECLINED,
                username)) {
            throw new PendingPaymentException();
        }
    }

    /** The user's pending payments, oldest first. */
    @Transactional(readOnly = true)
    public List<Payment> pendingOf(String username) {
        return paymentRepository.findByStatusAndPaymentMethodUsernameOrderByCreatedAtAsc(
                PaymentStatus.DECLINED, username);
    }

    /**
     * BR8: charges a pending payment again on the user's default card. Approved: it is settled
     * and, with nothing else pending, new trips are allowed again. Declined: it stays pending.
     */
    @Transactional
    public Payment settle(String username, Long paymentId) {
        Payment payment = paymentRepository.findByIdAndPaymentMethodUsername(paymentId, username)
                .filter(found -> found.getStatus() == PaymentStatus.DECLINED)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
        PaymentMethod card = depositService.requireDefaultCard(username);
        PaymentResult result = paymentPort.charge(card.getGatewayToken(), payment.getAmount());
        if (!result.approved()) {
            throw new PaymentDeclinedException();
        }
        payment.markSettled(result.gatewayRef(), card);
        compensation.refundIfRolledBack(result.gatewayRef(), payment.getAmount());
        return paymentRepository.save(payment);
    }
}
