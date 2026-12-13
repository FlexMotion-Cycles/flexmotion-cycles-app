package pt.ua.tqs.flexmotion_cycles.services;

import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;

/**
 * Read model (US-13): one of the user's accessible bookings and the status of its payment.
 *
 * @param booking the booking, possibly moved to another vehicle or cancelled (BR23)
 * @param paymentStatus CAPTURED when paid, REFUNDED once given back; null if there is none
 */
public record AccessibleBookingSummary(AccessibleBooking booking, PaymentStatus paymentStatus) {

    /** BR23: cancelled, but the refund of its price has not gone through yet. */
    public boolean refundPending() {
        return booking.getStatus() == BookingStatus.CANCELLED
                && paymentStatus == PaymentStatus.CAPTURED;
    }
}
