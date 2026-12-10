package pt.ua.tqs.flexmotion_cycles.services;

import java.util.Objects;

import pt.ua.tqs.flexmotion_cycles.domain.Station;

/**
 * Where a lock closing ends a trip.
 *
 * @param station the station the vehicle is left at
 * @param overflow true in the station's overflow zone (BR11), false at one of its docks (BR9)
 */
public record TripEndPlace(Station station, boolean overflow) {

    public TripEndPlace {
        Objects.requireNonNull(station, "station");
    }
}
