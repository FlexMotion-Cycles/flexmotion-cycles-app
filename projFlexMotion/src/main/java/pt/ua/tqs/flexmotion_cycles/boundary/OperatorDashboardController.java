package pt.ua.tqs.flexmotion_cycles.boundary;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.OperatorDashboardService;

/** US-05: the operator dashboard; only operators reach /api/operator (SecurityConfig). */
@RestController
@RequestMapping("/api/operator")
public class OperatorDashboardController {

    private final OperatorDashboardService dashboardService;

    public OperatorDashboardController(OperatorDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public OperatorDashboardDto getDashboard() {
        return OperatorDashboardDto.from(dashboardService.dashboard());
    }
}