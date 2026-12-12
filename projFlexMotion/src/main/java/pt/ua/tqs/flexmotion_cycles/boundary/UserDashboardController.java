package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.services.UserDashboardService;

@RestController
@RequestMapping("/api")
public class UserDashboardController {

    private final UserDashboardService dashboardService;

    public UserDashboardController(UserDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }


    @GetMapping("/trips/active")
    public ResponseEntity<ActiveTripDto> getActiveTrip(Principal principal) {
        return dashboardService.activeTrip(principal.getName())
                .map(ActiveTripDto::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }


    @GetMapping("/trips")
    public List<PastTripDto> getPastTrips(Principal principal) {
        return dashboardService.pastTrips(principal.getName()).stream()
                .map(PastTripDto::from)
                .toList();
    }


    @GetMapping("/reservations")
    public List<ReservationSummaryDto> getReservations(Principal principal) {
        return dashboardService.reservations(principal.getName()).stream()
                .map(ReservationSummaryDto::from)
                .toList();
    }

    @GetMapping("/accessible-bookings")
    public List<AccessibleBookingSummaryDto> getAccessibleBookings(Principal principal) {
        return dashboardService.accessibleBookings(principal.getName()).stream()
                .map(AccessibleBookingSummaryDto::from)
                .toList();
    }
}
