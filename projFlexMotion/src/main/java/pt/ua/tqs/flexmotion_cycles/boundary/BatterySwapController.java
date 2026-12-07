package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.BatterySwapTaskService;

/** Battery swaps recorded by operators (US-22); /api/vehicles is for operators (SecurityConfig). */
@RestController
@RequestMapping("/api/vehicles")
public class BatterySwapController {

    private final BatterySwapTaskService batterySwapTaskService;

    public BatterySwapController(BatterySwapTaskService batterySwapTaskService) {
        this.batterySwapTaskService = batterySwapTaskService;
    }

    /** Records the battery swap of the vehicle's open task (BR15). */
    @PostMapping("/{code}/battery-swap")
    public BatterySwapTaskDto recordSwap(@PathVariable String code, Principal principal) {
        return BatterySwapTaskDto.from(
                batterySwapTaskService.recordSwap(principal.getName(), code));
    }
}
