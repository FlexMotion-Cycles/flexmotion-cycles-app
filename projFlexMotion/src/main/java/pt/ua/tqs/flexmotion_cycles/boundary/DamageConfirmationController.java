package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.DamageLiabilityService;

@RestController
@RequestMapping("/api/maintenance-tickets/{id}/damage-confirmation")
public class DamageConfirmationController {

    private final DamageLiabilityService damageLiabilityService;

    public DamageConfirmationController(DamageLiabilityService damageLiabilityService) {
        this.damageLiabilityService = damageLiabilityService;
    }

    @PostMapping
    public MaintenanceTicketDto confirm(@PathVariable Long id,
            @Valid @RequestBody DamageConfirmationRequest request, Principal principal) {
        return MaintenanceTicketDto.from(damageLiabilityService.confirmDamage(
                principal.getName(), id, request.repairCost()));
    }
}
