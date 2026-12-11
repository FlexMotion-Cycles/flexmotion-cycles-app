package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class DamageConfirmationNotAllowedException extends RuntimeException {

    public DamageConfirmationNotAllowedException(Long ticketId) {
        super("Only the technician assigned to ticket " + ticketId + " can confirm the damage");
    }
}
