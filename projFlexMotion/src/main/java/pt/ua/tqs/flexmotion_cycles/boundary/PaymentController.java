package pt.ua.tqs.flexmotion_cycles.boundary;

import java.security.Principal;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.ua.tqs.flexmotion_cycles.dto.PaymentResponse;
import pt.ua.tqs.flexmotion_cycles.services.PendingPaymentService;

/** Payments the authenticated end user still owes, and their settlement (US-15, BR8). */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PendingPaymentService pendingPaymentService;

    public PaymentController(PendingPaymentService pendingPaymentService) {
        this.pendingPaymentService = pendingPaymentService;
    }

    @GetMapping("/pending")
    public List<PaymentResponse> pending(Principal principal) {
        return pendingPaymentService.pendingOf(principal.getName()).stream()
                .map(PaymentResponse::from)
                .toList();
    }

    /** 200 with the paid payment; 402 when the sandbox declines it again; 404 if not pending. */
    @PostMapping("/{id}/settle")
    public PaymentResponse settle(@PathVariable Long id, Principal principal) {
        return PaymentResponse.from(pendingPaymentService.settle(principal.getName(), id));
    }
}
