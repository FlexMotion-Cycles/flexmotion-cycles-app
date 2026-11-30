package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** The notification (e.g. the confirmation email) could not be sent. */
public class NotificationFailedException extends RuntimeException {

    public NotificationFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}