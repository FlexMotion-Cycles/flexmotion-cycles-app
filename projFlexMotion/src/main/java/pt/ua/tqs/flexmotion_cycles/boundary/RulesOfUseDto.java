package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.services.RulesOfUse;

/**
 * The rules of use in force, with the warning shown to the client manager (BR18).
 *
 * @param maxTripMinutes maximum trip duration
 * @param validFrom when it was set; null while the configured value applies
 * @param notice reminder that changes do not affect what already started
 */
public record RulesOfUseDto(int maxTripMinutes, Instant validFrom, String notice) {

    static final String CHANGES_APPLY_NOTICE =
            "Changes apply only to trips and bookings started after the change";

    static RulesOfUseDto from(RulesOfUse rules) {
        return new RulesOfUseDto(rules.maxTripMinutes(), rules.validFrom(), CHANGES_APPLY_NOTICE);
    }
}