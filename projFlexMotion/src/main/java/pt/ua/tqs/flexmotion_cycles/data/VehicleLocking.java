package pt.ua.tqs.flexmotion_cycles.data;

import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

/** Optimistic locking of a vehicle that may already be loaded in the current transaction. */
public interface VehicleLocking {

    /**
     * Bumps the vehicle's version when the transaction commits, so a concurrent change of the
     * same vehicle fails. Unlike a query with a lock mode, it also works on a loaded vehicle.
     */
    Vehicle lockForChange(Vehicle vehicle);
}
