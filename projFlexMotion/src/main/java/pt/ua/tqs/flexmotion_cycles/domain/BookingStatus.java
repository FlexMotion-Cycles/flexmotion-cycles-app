package pt.ua.tqs.flexmotion_cycles.domain;

/**
 * Accessible booking states (docs/umlflexmotion.jpeg). US-16 creates CONFIRMED bookings; the
 * other states come with the hub operations, no-shows and reallocation (US-18, US-19, US-06).
 */
public enum BookingStatus {
    CONFIRMED,
    IN_PROGRESS,
    COMPLETED,
    NO_SHOW,
    CANCELLED
}
