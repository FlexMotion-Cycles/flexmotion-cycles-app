package pt.ua.tqs.flexmotion_cycles.services;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;

/**
 * The one way a vehicle stops serving its reservation and bookings (BR23): the listeners
 * reallocate them in the caller's transaction, before the vehicle leaves service.
 */
@Component
public class VehicleUnavailability {

    private final ApplicationEventPublisher events;
    private final VehicleLifecycle lifecycle = new VehicleLifecycle();

    public VehicleUnavailability(ApplicationEventPublisher events) {
        this.events = events;
    }

    /**
     * A fault, a damage report, a staff ticket or a low battery: an AVAILABLE or RESERVED
     * vehicle has its bookings reallocated, which also releases a reserved one, and then moves to
     * MAINTENANCE. A vehicle in use moves at the end of its trip; one already out of service is
     * left as it is.
     */
    public void moveToMaintenance(Vehicle vehicle) {
        VehicleState state = vehicle.getState();
        if (state != VehicleState.AVAILABLE && state != VehicleState.RESERVED) {
            return;
        }
        events.publishEvent(new VehicleUnavailableEvent(vehicle));
        if (vehicle.getState() == VehicleState.AVAILABLE) {
            lifecycle.apply(vehicle, VehicleState.MAINTENANCE);
        }
    }

    /** The operator already took the vehicle out of service (US-04): reallocate its bookings. */
    public void announce(Vehicle vehicle) {
        events.publishEvent(new VehicleUnavailableEvent(vehicle));
    }
}
