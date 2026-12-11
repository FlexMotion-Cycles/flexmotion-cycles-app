package pt.ua.tqs.flexmotion_cycles.boundary;

import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.tqs.flexmotion_cycles.services.AccessibleBookingService;

/** Bookings of accessible vehicles for a day and time (US-16). */
@RestController
@RequestMapping("/api/accessible-bookings")
public class AccessibleBookingController {

    private final AccessibleBookingService bookingService;

    public AccessibleBookingController(AccessibleBookingService bookingService) {
        this.bookingService = bookingService;
    }

    /** 201: the vehicle is booked for the window and its fixed price was charged (BR20). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccessibleBookingDto book(@Valid @RequestBody AccessibleBookingRequest request,
            Principal principal) {
        return AccessibleBookingDto.from(bookingService.book(principal.getName(),
                request.vehicleCode(), request.returnStationId(), request.day(),
                request.start(), request.end(), request.passenger()));
    }

    /** A booking of the authenticated user; another user's booking is not found. */
    @GetMapping("/{id}")
    public AccessibleBookingDto getBooking(@PathVariable Long id, Principal principal) {
        return AccessibleBookingDto.from(bookingService.findBooking(principal.getName(), id));
    }
}
