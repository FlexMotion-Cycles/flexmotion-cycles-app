package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class TechnicianNotEligibleException extends RuntimeException {

    public TechnicianNotEligibleException(Long userId) {
        super("User " + userId + " is not an operator and cannot be assigned to a ticket");
    }
}
