package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import pt.ua.tqs.flexmotion_cycles.services.HubOperationsService;

/**
 * US-18: hub technicians see today's bookings at their hubs and record each start and return;
 * US-19: they mark a passenger who has not arrived as no-show.
 * Only operators reach /api/operator (SecurityConfig); the service checks the hub.
 */
@RestController
@RequestMapping("/api/operator/hub")
public class HubOperationsController {

    private final HubOperationsService hubOperations;

    public HubOperationsController(HubOperationsService hubOperations) {
        this.hubOperations = hubOperations;
    }

    /** Today's pick-ups and expected returns at the technician's hubs, by time. */
    @GetMapping("/agenda")
    public List<HubAgendaEntryDto> getAgenda(Principal principal) {
        return hubOperations.agendaFor(principal.getName()).stream()
                .map(HubAgendaEntryDto::from)
                .toList();
    }

    /** 403 unless a technician of the pick-up hub; 409 unless confirmed for today. */
    @PostMapping("/bookings/{id}/start")
    public HubBookingDto start(@PathVariable Long id, Principal principal) {
        return HubBookingDto.from(hubOperations.start(principal.getName(), id));
    }

    /** 403 unless a technician of the return hub; 409 unless the booking is in progress. */
    @PostMapping("/bookings/{id}/return")
    public HubBookingDto recordReturn(@PathVariable Long id,
            @Valid @RequestBody HubReturnRequest request, Principal principal) {
        return HubBookingDto.from(hubOperations.recordReturn(principal.getName(), id,
                request.condition(), request.note()));
    }

    /**
     * BR22: 403 unless a technician of the pick-up hub; 409 unless the booking is confirmed and
     * the no-show wait after its start has passed. The fixed price is not refunded.
     */
    @PostMapping("/bookings/{id}/no-show")
    public HubBookingDto markNoShow(@PathVariable Long id, Principal principal) {
        return HubBookingDto.from(hubOperations.markNoShow(principal.getName(), id));
    }
}