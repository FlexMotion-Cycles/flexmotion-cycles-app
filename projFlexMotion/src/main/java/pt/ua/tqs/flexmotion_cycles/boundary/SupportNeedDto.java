package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Set;

import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** A support need and the types it gives access to, as the client manager sees it (US-17). */
public record SupportNeedDto(Long id, String name, Set<VehicleType> eligibleTypes) {

    static SupportNeedDto from(SupportNeed need) {
        return new SupportNeedDto(need.getId(), need.getName(), need.getEligibleTypes());
    }
}
