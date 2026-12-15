package pt.ua.tqs.flexmotion_cycles;

import java.util.Set;

import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Passenger;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** Synthetic passengers and support needs for tests (US-17); all names are fictional. */
public final class TestPassengers {

    /** Helena's father in scenario C4 of the Product Specs; a fictional person. */
    public static final String PASSENGER_NAME = "António Sousa";

    private static final String NEED_PREFIX = "Test support need for ";

    private TestPassengers() {
    }

    /** A support need, not saved, that gives access to the given type. */
    public static SupportNeed needFor(VehicleType type) {
        return new SupportNeed(NEED_PREFIX + type, Set.of(type));
    }

    /** A passenger who uses a wheelchair, with one support need for the given type. */
    public static Passenger passengerFor(VehicleType type) {
        return passengerWith(needFor(type));
    }

    /** A passenger who uses a wheelchair, with the given support need and no notes. */
    public static Passenger passengerWith(SupportNeed need) {
        return new Passenger(PASSENGER_NAME, true, Set.of(need), null);
    }

    /** The saved support need for the type, saved the first time; ITs share the database. */
    public static SupportNeed savedNeedFor(SupportNeedRepository repository, VehicleType type) {
        String name = NEED_PREFIX + type;
        return repository.findAll().stream()
                .filter(need -> need.getName().equals(name))
                .findFirst()
                .orElseGet(() -> repository.save(new SupportNeed(name, Set.of(type))));
    }

    /** Deletes the needs saved by {@link #savedNeedFor}, after the bookings that use them. */
    public static void deleteSavedNeeds(SupportNeedRepository repository) {
        repository.deleteAll(repository.findAll().stream()
                .filter(need -> need.getName().startsWith(NEED_PREFIX))
                .toList());
    }
}
