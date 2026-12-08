package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.LocalTime;
import java.util.List;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.services.StationAvailability;

/** An accessible hub with its access, technician hours and bookable vehicles (US-16). */
public record AccessibleHubDto(Long id, String name, double latitude, double longitude,
        long freeDocks, boolean stepFreeAccess, LocalTime technicianFrom,
        LocalTime technicianTo, List<AvailableVehicleDto> availableVehicles) {

    static AccessibleHubDto from(StationAvailability availability) {
        Station hub = availability.station();
        return new AccessibleHubDto(hub.getId(), hub.getName(), hub.getLatitude(),
                hub.getLongitude(), availability.freeDocks(),
                Boolean.TRUE.equals(hub.getStepFreeAccess()), hub.getTechnicianFrom(),
                hub.getTechnicianTo(),
                availability.availableVehicles().stream().map(AvailableVehicleDto::from).toList());
    }
}
