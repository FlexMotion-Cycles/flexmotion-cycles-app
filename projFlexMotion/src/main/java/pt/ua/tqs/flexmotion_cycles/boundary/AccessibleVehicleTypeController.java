package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** The accessible vehicle types and who each one suits, to choose a vehicle (US-16). */
@RestController
@RequestMapping("/api/accessible-vehicle-types")
public class AccessibleVehicleTypeController {

    @GetMapping
    public List<AccessibleVehicleTypeDto> listAccessibleVehicleTypes() {
        return VehicleType.accessibleTypes().stream().map(AccessibleVehicleTypeDto::from).toList();
    }
}
