package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.flexmotion_cycles.services.SupportNeedService;

/**
 * The accessible vehicle types, who each one suits (US-16) and the support needs that give
 * access to it (US-17), to choose a vehicle and book it.
 */
@RestController
@RequestMapping("/api/accessible-vehicle-types")
public class AccessibleVehicleTypeController {

    private final SupportNeedService supportNeedService;

    public AccessibleVehicleTypeController(SupportNeedService supportNeedService) {
        this.supportNeedService = supportNeedService;
    }

    @GetMapping
    public List<AccessibleVehicleTypeDto> listAccessibleVehicleTypes() {
        return supportNeedService.byAccessibleType().entrySet().stream()
                .map(entry -> AccessibleVehicleTypeDto.from(entry.getKey(), entry.getValue()))
                .toList();
    }
}
