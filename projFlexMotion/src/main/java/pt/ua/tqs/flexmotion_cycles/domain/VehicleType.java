package pt.ua.tqs.flexmotion_cycles.domain;

import java.util.Arrays;
import java.util.List;

public enum VehicleType {
    E_BIKE(false, "A pedal-assisted bike for everyday trips around the city."),
    CARGO_E_BIKE(false,
            "A pedal-assisted bike with a front box for shopping, children or luggage."),
    WHEELCHAIR_BIKE(true, "A companion pedals while the passenger rides in their own wheelchair,"
            + " strapped to a front platform."),
    HANDBIKE(true, "Pedalled with the arms, for riders with little or no use of their legs."),
    ADAPTED_TRICYCLE(true, "An electric tricycle that lets riders who need extra balance, such as"
            + " older people, pedal alone with stability.");

    private final boolean accessible;
    private final String description;

    VehicleType(boolean accessible, String description) {
        this.accessible = accessible;
        this.description = description;
    }

    /** Accessible vehicles are only used through accessible bookings (BR19). */
    public boolean isAccessible() {
        return accessible;
    }

    /** Who this type suits, shown when choosing an accessible vehicle (US-16). */
    public String getDescription() {
        return description;
    }

    /** The types of the accessible service, in declaration order (BR19). */
    public static List<VehicleType> accessibleTypes() {
        return Arrays.stream(values()).filter(VehicleType::isAccessible).toList();
    }
}
