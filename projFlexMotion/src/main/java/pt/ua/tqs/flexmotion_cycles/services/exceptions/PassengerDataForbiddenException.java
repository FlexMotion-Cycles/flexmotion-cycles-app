package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** Thrown when someone other than the booking's hub technicians asks for its passenger data. */
public class PassengerDataForbiddenException extends RuntimeException {

    public PassengerDataForbiddenException(Long bookingId) {
        super("Only the technicians of the hubs of booking " + bookingId
                + " can see its passenger");
    }
}
