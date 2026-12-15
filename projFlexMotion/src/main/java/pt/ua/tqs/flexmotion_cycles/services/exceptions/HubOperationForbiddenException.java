package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** A hub operation asked for by someone who is not a technician of that hub (US-18). */
public class HubOperationForbiddenException extends RuntimeException {

    public HubOperationForbiddenException(Long bookingId, String hubName) {
        super("Only the technicians of " + hubName + " can record this for booking "
                + bookingId);
    }
}