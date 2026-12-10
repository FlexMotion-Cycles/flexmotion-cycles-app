package pt.ua.tqs.flexmotion_cycles.services;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DuplicateSupportNeedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidVehicleTypeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.SupportNeedNotFoundException;

/**
 * The support needs the client manager accepts in the accessible service and the accessible
 * vehicle types each one gives access to (US-17, BR19).
 */
@Service
public class SupportNeedService {

    private final SupportNeedRepository supportNeedRepository;

    public SupportNeedService(SupportNeedRepository supportNeedRepository) {
        this.supportNeedRepository = supportNeedRepository;
    }

    /** The catalogue, by name. */
    @Transactional(readOnly = true)
    public List<SupportNeed> list() {
        return supportNeedRepository.findAllByOrderByNameAsc();
    }

    /**
     * Adds a support need that gives access to the given accessible vehicle types.
     *
     * @throws InvalidVehicleTypeException if there is no type or a type is not accessible
     * @throws DuplicateSupportNeedException if another need has the same name, in any case
     */
    @Transactional
    public SupportNeed create(String name, Set<VehicleType> eligibleTypes) {
        requireEligibleTypes(eligibleTypes);
        String trimmedName = name.strip();
        if (supportNeedRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new DuplicateSupportNeedException(trimmedName);
        }
        return supportNeedRepository.save(new SupportNeed(trimmedName, eligibleTypes));
    }

    /**
     * Sets the types a support need gives access to. Bookings already made keep their needs;
     * the new types apply to bookings made from now on.
     *
     * @throws SupportNeedNotFoundException if the need does not exist
     * @throws InvalidVehicleTypeException if there is no type or a type is not accessible
     */
    @Transactional
    public SupportNeed changeEligibleTypes(Long supportNeedId, Set<VehicleType> eligibleTypes) {
        SupportNeed need = supportNeedRepository.findById(supportNeedId)
                .orElseThrow(() -> new SupportNeedNotFoundException(supportNeedId));
        requireEligibleTypes(eligibleTypes);
        need.changeEligibleTypes(eligibleTypes);
        return supportNeedRepository.save(need);
    }

    /** At least one type, and only accessible ones (BR19). */
    private static void requireEligibleTypes(Set<VehicleType> eligibleTypes) {
        if (eligibleTypes.isEmpty()) {
            throw new InvalidVehicleTypeException(
                    "A support need must give access to at least one accessible vehicle type");
        }
        if (eligibleTypes.stream().anyMatch(type -> !type.isAccessible())) {
            throw new InvalidVehicleTypeException(
                    "A support need gives access only to accessible vehicle types (BR19)");
        }
    }
}
