package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Instant;

/**
 * Read model (US-23): the rules of use in force.
 *
 * @param maxTripMinutes maximum trip duration (BR18)
 * @param validFrom when the client manager set it; null while the configured value applies
 */
public record RulesOfUse(int maxTripMinutes, Instant validFrom) {
}
