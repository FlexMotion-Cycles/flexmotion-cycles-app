package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.MaintenanceTicketService;

@RestController
@RequestMapping("/api/trips/{tripId}/damage-reports")
public class DamageReportController {

    private final MaintenanceTicketService maintenanceTicketService;

    public DamageReportController(MaintenanceTicketService maintenanceTicketService) {
        this.maintenanceTicketService = maintenanceTicketService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceTicketDto report(@PathVariable Long tripId,
            @Valid @RequestBody DamageReportRequest request, Principal principal) {
        return MaintenanceTicketDto.from(maintenanceTicketService.reportDamage(
                principal.getName(), tripId, request.description()));
    }
}
