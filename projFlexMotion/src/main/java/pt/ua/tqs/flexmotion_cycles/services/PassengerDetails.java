package pt.ua.tqs.flexmotion_cycles.services;

import java.util.Set;

/** The passenger of a booking as requested, with the ids of their support needs (US-17). */
public record PassengerDetails(String name, boolean usesWheelchair, Set<Long> supportNeedIds,
        String notes) {
}
