package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.flexmotion_cycles.dto.UserResponse;
import pt.ua.tqs.flexmotion_cycles.services.MaintenanceTicketService;

@RestController
@RequestMapping("/api/maintenance-tickets")
public class MaintenanceTicketController {

    private final MaintenanceTicketService maintenanceTicketService;

    public MaintenanceTicketController(MaintenanceTicketService maintenanceTicketService) {
        this.maintenanceTicketService = maintenanceTicketService;
    }

    /** The open tickets, due first at the top (US-20). */
    @GetMapping
    public List<MaintenanceTicketDto> openTickets() {
        return maintenanceTicketService.openTickets().stream()
                .map(MaintenanceTicketDto::from)
                .toList();
    }

    /** The operators a ticket can be assigned to, by name. */
    @GetMapping("/technicians")
    public List<UserResponse> technicians() {
        return maintenanceTicketService.technicians().stream()
                .map(UserResponse::from)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MaintenanceTicketDto open(@Valid @RequestBody MaintenanceTicketRequest request) {
        return MaintenanceTicketDto.from(maintenanceTicketService.openByStaff(
                request.vehicleCode(), request.description()));
    }

    @PostMapping("/{id}/close")
    public MaintenanceTicketDto close(@PathVariable Long id, Principal principal) {
        return MaintenanceTicketDto.from(
                maintenanceTicketService.close(principal.getName(), id));
    }

    @PutMapping("/{id}/technician")
    public MaintenanceTicketDto assign(@PathVariable Long id,
            @Valid @RequestBody TechnicianAssignmentRequest request) {
        return MaintenanceTicketDto.from(
                maintenanceTicketService.assignTechnician(id, request.technicianId()));
    }
}