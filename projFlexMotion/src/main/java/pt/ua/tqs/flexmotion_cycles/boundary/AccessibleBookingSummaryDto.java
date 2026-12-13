package pt.ua.tqs.flexmotion_cycles.boundary;

import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.services.AccessibleBookingSummary;

/** An accessible booking on the user's dashboard (US-13) and what happened to its price (BR23). */
public record AccessibleBookingSummaryDto(AccessibleBookingDto booking,
        PaymentStatus paymentStatus, boolean refundPending) {

    static AccessibleBookingSummaryDto from(AccessibleBookingSummary summary) {
        return new AccessibleBookingSummaryDto(AccessibleBookingDto.from(summary.booking()),
                summary.paymentStatus(), summary.refundPending());
    }
}
