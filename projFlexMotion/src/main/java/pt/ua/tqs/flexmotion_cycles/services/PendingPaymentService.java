package pt.ua.tqs.flexmotion_cycles.services;

import org.springframework.stereotype.Service;

import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;

/** Payments the user still owes (BR8): any DECLINED payment, of a trip or a reservation fee. */
@Service
public class PendingPaymentService {

    private final PaymentRepository paymentRepository;

    public PendingPaymentService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    /** BR8: new trips and reservations are refused while a payment is pending. */
    public void requireNoPendingPayment(String username) {
        if (paymentRepository.existsByStatusAndPaymentMethodUsername(PaymentStatus.DECLINED,
                username)) {
            throw new PendingPaymentException();
        }
    }
}
