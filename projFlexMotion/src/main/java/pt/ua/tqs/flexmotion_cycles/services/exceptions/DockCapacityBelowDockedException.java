package pt.ua.tqs.flexmotion_cycles.services.exceptions;

/** BR18: a station's dock capacity cannot go below the vehicles docked there. */
public class DockCapacityBelowDockedException extends RuntimeException {

    public DockCapacityBelowDockedException(Long stationId, int dockCapacity, long docked) {
        super("Station " + stationId + " has " + docked + " vehicles docked, so its capacity "
                + "cannot be " + dockCapacity);
    }
}
