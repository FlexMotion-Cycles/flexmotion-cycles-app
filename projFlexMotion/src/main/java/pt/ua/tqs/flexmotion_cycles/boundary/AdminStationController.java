package pt.ua.tqs.flexmotion_cycles.boundary;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.StationService;

/** The platform admin staffs the accessible hubs with technicians (US-17). */
@RestController
@RequestMapping("/api/admin/stations/{stationId}/technicians/{userId}")
public class AdminStationController {

    private final StationService stationService;

    public AdminStationController(StationService stationService) {
        this.stationService = stationService;
    }

    /** Makes the operator a technician of the hub; doing it twice changes nothing. */
    @PutMapping
    public HubTechniciansDto assign(@PathVariable Long stationId, @PathVariable Long userId) {
        return HubTechniciansDto.from(stationService.assignTechnician(stationId, userId));
    }

    /** The user is no longer a technician of the hub. */
    @DeleteMapping
    public HubTechniciansDto remove(@PathVariable Long stationId, @PathVariable Long userId) {
        return HubTechniciansDto.from(stationService.removeTechnician(stationId, userId));
    }
}
