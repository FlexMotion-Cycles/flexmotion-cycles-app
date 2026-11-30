package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** The confirmation link is unknown or was already used: it works only once (US-01). */
public class InvalidConfirmationLinkException extends RuntimeException {

    public InvalidConfirmationLinkException() {
        super("This confirmation link is not valid or was already used");
    }
}