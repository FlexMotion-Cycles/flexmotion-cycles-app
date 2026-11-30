package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** BR2: an account with an unverified email cannot reserve or start a trip. */
public class EmailNotVerifiedException extends RuntimeException {

    public EmailNotVerifiedException() {
        super("Confirm your email before you reserve or start a trip");
    }
}