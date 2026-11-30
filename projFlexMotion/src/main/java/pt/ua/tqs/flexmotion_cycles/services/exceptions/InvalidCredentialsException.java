package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** Unknown email or wrong password: the message never says which one. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("The email or password is not correct");
    }
}