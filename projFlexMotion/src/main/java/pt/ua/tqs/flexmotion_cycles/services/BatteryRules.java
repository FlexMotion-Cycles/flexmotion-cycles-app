package pt.ua.tqs.flexmotion_cycles.services;

/**
 * The one minimum battery level of the fleet (ServicePolicy.minBatteryPercent in the domain
 * model), shared by the rules that depend on it so they cannot drift apart.
 */
public final class BatteryRules {

    /**
     * Minimum battery level (%). BR4: below it a vehicle cannot be booked or unlocked.
     * BR15: below it telemetry opens a battery-swap task (19 % = task, 20 % = no task).
     */
    public static final int MIN_BATTERY_LEVEL = 20;

    private BatteryRules() {
        // Constants only.
    }
}
