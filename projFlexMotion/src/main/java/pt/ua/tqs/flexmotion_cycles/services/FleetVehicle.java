package pt.ua.tqs.flexmotion_cycles.services;

import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

/**
 * Read model: a vehicle as its latest telemetry reported it. The battery level is null until
 * the first reading; {@code lowBattery} flags a reported level below the critical one (BR15).
 */
public record FleetVehicle(Vehicle vehicle, Integer batteryLevel, boolean lowBattery) {
}