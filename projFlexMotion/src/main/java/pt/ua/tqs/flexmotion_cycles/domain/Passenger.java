package pt.ua.tqs.flexmotion_cycles.domain;

import java.util.Set;

/**
 * Who rides an accessible vehicle and what they need (US-17, BR19). The wheelchair use, support
 * needs and notes are health data: only the technicians of the booking's hubs see them.
 *
 * @param name the passenger, who may not be the user who books
 * @param usesWheelchair whether the passenger uses a wheelchair
 * @param supportNeeds at least one support need
 * @param notes free-text notes for the technician; optional
 */
public record Passenger(String name, boolean usesWheelchair, Set<SupportNeed> supportNeeds,
        String notes) {

    /** Longest passenger name. */
    public static final int NAME_MAX_LENGTH = 100;

    /** Longest free-text notes for the technician. */
    public static final int NOTES_MAX_LENGTH = 500;

    public Passenger {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("The passenger must be named");
        }
        if (supportNeeds == null || supportNeeds.isEmpty()) {
            throw new IllegalArgumentException(
                    "A passenger has at least one support need (BR19)");
        }
        supportNeeds = Set.copyOf(supportNeeds);
    }
}
