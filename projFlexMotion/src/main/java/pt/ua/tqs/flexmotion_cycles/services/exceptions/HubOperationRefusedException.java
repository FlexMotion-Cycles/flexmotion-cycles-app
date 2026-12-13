package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** The booking or its vehicle is not in a state that allows this hub operation (US-18). */
public class HubOperationRefusedException extends RuntimeException {

    public HubOperationRefusedException(String message) {
        super(message);
    }
}