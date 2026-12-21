package pt.ua.tqs.flexmotion_cycles.boundary;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the Thymeleaf pages of the web UI. The pages hold no business data: their scripts
 * call the REST API, as in docs/architecture.jpeg (Web UI -> HTTP -> REST API).
 */
@Controller
public class WebUiController {

    @GetMapping("/")
    public String home() {
        return "home";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    /** Sign-up (US-01): name, email, date of birth and password. */
    @GetMapping("/signup")
    public String signUp() {
        return "signup";
    }

    /** Page the confirmation link opens; it sends the token only when the user confirms. */
    @GetMapping("/confirm-email")
    public String confirmEmail() {
        return "confirm-email";
    }

    /** Find an e-bike (US-09): stations with free docks and the e-bikes that can be unlocked. */
    @GetMapping("/stations")
    public String stations() {
        return "stations";
    }

    /** My dashboard (US-13): trip in progress, past trips and reservations, what is owed. */
    @GetMapping("/dashboard")
    public String dashboard() {
        return "dashboard";
    }

    /** Payments (US-14, US-15): the linked cards and the payments the user still owes. */
    @GetMapping("/payments")
    public String payments() {
        return "payments";
    }

    /** Book an accessible vehicle (US-16): types, hubs with a technician and the booking form. */
    @GetMapping("/accessible")
    public String accessible() {
        return "accessible";
    }

    /** Operator dashboard (US-05): fleet, station occupancy and open tickets with SLA alerts. */
    @GetMapping("/operator")
    public String operator() {
        return "operator";
    }

    /** Hub agenda (US-18): today's pick-ups and returns at the technician's hubs. */
    @GetMapping("/hub")
    public String hub() {
        return "hub";
    }

    /** Maintenance tickets (US-20, US-21): open, assign, close and confirm damage. */
    @GetMapping("/maintenance")
    public String maintenance() {
        return "maintenance";
    }

    /** Fleet management (US-03, US-04, US-22): register, change state, swap and remove. */
    @GetMapping("/fleet")
    public String fleet() {
        return "fleet";
    }

    /** Client back office (US-17, US-23, US-24): indicators, rules of use and support needs. */
    @GetMapping("/client")
    public String client() {
        return "client";
    }

    /** Platform admin (US-02, US-17): staff roles and the technicians of each hub. */
    @GetMapping("/admin")
    public String admin() {
        return "admin";
    }
}