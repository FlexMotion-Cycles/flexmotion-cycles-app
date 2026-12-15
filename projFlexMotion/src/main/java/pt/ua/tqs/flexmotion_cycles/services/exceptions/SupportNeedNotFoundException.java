package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** Thrown when a request refers to a support need that does not exist (US-17). */
public class SupportNeedNotFoundException extends RuntimeException {

    public SupportNeedNotFoundException(Long supportNeedId) {
        super("Support need " + supportNeedId + " does not exist");
    }
}
