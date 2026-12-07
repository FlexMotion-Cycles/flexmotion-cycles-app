package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** BR18: the maximum trip duration must stay within the contract limits. */
public class MaxTripDurationOutOfRangeException extends RuntimeException {

    public MaxTripDurationOutOfRangeException(int maxTripMinutes, int minMinutes, int maxMinutes) {
        super("The maximum trip duration must be between " + minMinutes + " and " + maxMinutes
                + " minutes, not " + maxTripMinutes);
    }
}
