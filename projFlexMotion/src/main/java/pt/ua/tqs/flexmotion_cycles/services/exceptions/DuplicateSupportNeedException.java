package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** Thrown when another support need already has the same name, whatever its case (US-17). */
public class DuplicateSupportNeedException extends RuntimeException {

    public DuplicateSupportNeedException(String name) {
        super("A support need named " + name + " already exists");
    }
}
