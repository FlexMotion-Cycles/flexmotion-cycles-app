package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** A swap was recorded for a vehicle that has no open battery-swap task. */
public class NoOpenBatterySwapTaskException extends RuntimeException {

    public NoOpenBatterySwapTaskException(String vehicleCode) {
        super("Vehicle " + vehicleCode + " has no open battery-swap task");
    }
}
