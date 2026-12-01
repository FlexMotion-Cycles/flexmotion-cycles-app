package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class TicketCloseNotAllowedException extends RuntimeException {

    public TicketCloseNotAllowedException(Long ticketId) {
        super("Only the technician assigned to ticket " + ticketId + " can close it");
    }
}
