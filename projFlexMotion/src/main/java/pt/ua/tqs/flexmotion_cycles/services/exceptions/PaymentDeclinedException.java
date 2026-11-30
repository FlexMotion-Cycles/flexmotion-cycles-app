package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** The payment sandbox declined a charge, so the payment stays pending (BR8). */
public class PaymentDeclinedException extends RuntimeException {

    public PaymentDeclinedException() {
        super("The payment sandbox declined the charge");
    }
}
