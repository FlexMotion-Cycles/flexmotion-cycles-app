package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.constraints.NotNull;

/** New maximum trip duration in minutes; BR18 limits are checked by the service. */
public record MaxTripDurationRequest(@NotNull Integer maxTripMinutes) {
}
