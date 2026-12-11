package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.AccessibleBookingService;

/** Hub technicians read the passenger data of their hubs' bookings (US-17). */
@RestController
@RequestMapping("/api/operator/accessible-bookings")
public class TechnicianBookingController {

    private final AccessibleBookingService bookingService;

    public TechnicianBookingController(AccessibleBookingService bookingService) {
        this.bookingService = bookingService;
    }

    /** 403 unless the operator is a technician of the pick-up or the return hub. */
    @GetMapping("/{id}")
    public TechnicianBookingDto getBooking(@PathVariable Long id, Principal principal) {
        return TechnicianBookingDto.from(
                bookingService.findForTechnician(principal.getName(), id));
    }
}
