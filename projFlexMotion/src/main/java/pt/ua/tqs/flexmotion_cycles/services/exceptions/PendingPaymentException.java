package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** BR8: a user with a pending payment cannot start a trip or reserve until it is settled. */
public class PendingPaymentException extends RuntimeException {

    public PendingPaymentException() {
        super("A pending payment must be settled first");
    }
}
