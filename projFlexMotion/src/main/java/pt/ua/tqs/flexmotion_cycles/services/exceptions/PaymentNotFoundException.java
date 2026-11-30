package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** No pending payment with this id for the user (unknown, another user's or already paid). */
public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(Long id) {
        super("Pending payment " + id + " not found");
    }
}
