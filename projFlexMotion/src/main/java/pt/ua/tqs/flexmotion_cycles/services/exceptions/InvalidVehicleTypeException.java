package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** A vehicle type asked for where it cannot be used, e.g. a conventional type in the hub search. */
public class InvalidVehicleTypeException extends RuntimeException {

    public InvalidVehicleTypeException(String message) {
        super(message);
    }
}
