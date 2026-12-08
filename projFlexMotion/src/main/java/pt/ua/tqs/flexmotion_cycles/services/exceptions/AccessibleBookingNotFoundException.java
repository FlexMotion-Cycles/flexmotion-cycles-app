package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** No accessible booking with this id belongs to the user. */
public class AccessibleBookingNotFoundException extends RuntimeException {

    public AccessibleBookingNotFoundException(Long bookingId) {
        super("Accessible booking " + bookingId + " not found");
    }
}
