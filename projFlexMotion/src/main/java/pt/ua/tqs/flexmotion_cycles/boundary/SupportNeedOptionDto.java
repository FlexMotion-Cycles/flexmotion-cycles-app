package pt.ua.tqs.flexmotion_cycles.boundary;

import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;

/** A support need offered when booking a vehicle type (US-17). */
public record SupportNeedOptionDto(Long id, String name) {

    static SupportNeedOptionDto from(SupportNeed need) {
        return new SupportNeedOptionDto(need.getId(), need.getName());
    }
}
