package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class DamageConfirmationRefusedException extends RuntimeException {

    public DamageConfirmationRefusedException(Long ticketId) {
        super("Damage on ticket " + ticketId + " cannot be assigned to a previous rider");
    }
}
