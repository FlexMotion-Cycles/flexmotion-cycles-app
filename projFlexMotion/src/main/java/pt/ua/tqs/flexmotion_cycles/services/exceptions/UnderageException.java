package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** BR1: the user is under the minimum age on the registration date. */
public class UnderageException extends RuntimeException {

    public UnderageException(int minimumAge) {
        super("You must be at least " + minimumAge + " years old to create an account");
    }
}