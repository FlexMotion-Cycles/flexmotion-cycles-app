package pt.ua.tqs.flexmotion_cycles.data;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

/** Spring Data fragment of {@link VehicleRepository}. */
class VehicleLockingImpl implements VehicleLocking {

    private final EntityManager entityManager;

    VehicleLockingImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Vehicle lockForChange(Vehicle vehicle) {
        entityManager.lock(vehicle, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        return vehicle;
    }
}
