package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** The vehicle, hubs or time window break the accessible booking rules (BR19-BR21). */
public class AccessibleBookingRefusedException extends RuntimeException {

    public AccessibleBookingRefusedException(String message) {
        super(message);
    }
}
