package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** BR15: a vehicle waiting for a battery swap cannot return to AVAILABLE before it is recorded. */
public class BatterySwapPendingException extends RuntimeException {

    public BatterySwapPendingException(String vehicleCode) {
        super("Vehicle " + vehicleCode + " stays in maintenance until its battery swap is recorded");
    }
}
