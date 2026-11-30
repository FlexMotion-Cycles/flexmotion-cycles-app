package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class MaintenanceTicketNotFoundException extends RuntimeException {

    public MaintenanceTicketNotFoundException(Long ticketId) {
        super("Maintenance ticket " + ticketId + " not found");
    }
}
