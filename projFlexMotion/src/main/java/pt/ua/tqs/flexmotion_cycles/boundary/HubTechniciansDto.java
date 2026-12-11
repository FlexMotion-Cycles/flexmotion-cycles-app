package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.Comparator;
import java.util.List;

import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.dto.UserResponse;

/** An accessible hub and the operators who staff it as technicians (US-17). */
public record HubTechniciansDto(Long stationId, String stationName,
        List<UserResponse> technicians) {

    static HubTechniciansDto from(Station hub) {
        return new HubTechniciansDto(hub.getId(), hub.getName(), hub.getTechnicians().stream()
                .sorted(Comparator.comparing(User::getName))
                .map(UserResponse::from)
                .toList());
    }
}
