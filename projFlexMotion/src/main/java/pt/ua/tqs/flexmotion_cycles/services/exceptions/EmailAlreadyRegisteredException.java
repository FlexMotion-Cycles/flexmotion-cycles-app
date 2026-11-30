package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** The email is unique: another account already uses it (US-01). */
public class EmailAlreadyRegisteredException extends RuntimeException {

    public EmailAlreadyRegisteredException() {
        super("An account with this email already exists");
    }
}