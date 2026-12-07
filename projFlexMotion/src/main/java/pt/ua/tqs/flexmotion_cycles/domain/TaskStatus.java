package pt.ua.tqs.flexmotion_cycles.domain;

/** State of a {@link BatterySwapTask}: OPEN until the swap is recorded, then DONE. */
public enum TaskStatus {
    OPEN,
    DONE
}
