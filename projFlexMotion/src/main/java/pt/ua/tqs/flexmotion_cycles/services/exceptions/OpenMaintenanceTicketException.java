package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** US-04: a vehicle with an open maintenance ticket cannot return to AVAILABLE before it closes. */
public class OpenMaintenanceTicketException extends RuntimeException {

    public OpenMaintenanceTicketException(String vehicleCode) {
        super("Vehicle " + vehicleCode + " stays in maintenance until its open ticket is closed");
    }
}