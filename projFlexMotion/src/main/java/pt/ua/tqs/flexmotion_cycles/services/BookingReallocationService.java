package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

/**
 * BR23: when a vehicle becomes unavailable, each of its bookings moves to another vehicle of the
 * same type at the same station; if there is none, the booking is cancelled and its price
 * refunded.
 */
@Service
public class BookingReallocationService {

    private final AccessibleBookingRepository bookingRepository;
    private final VehicleRepository vehicleRepository;
    private final AccessibleBookingPaymentService bookingPayments;
    private final Clock clock;

    public BookingReallocationService(AccessibleBookingRepository bookingRepository,
            VehicleRepository vehicleRepository, AccessibleBookingPaymentService bookingPayments,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.vehicleRepository = vehicleRepository;
        this.bookingPayments = bookingPayments;
        this.clock = clock;
    }

    /** Runs in the transaction that makes the vehicle unavailable: both commit or neither. */
    @EventListener
    @Transactional
    public void onVehicleUnavailable(VehicleUnavailableEvent event) {
        Vehicle vehicle = event.vehicle();
        Instant now = clock.instant();
        bookingRepository
                .findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(vehicle,
                        BookingStatus.CONFIRMED, now)
                .forEach(booking -> reallocate(booking, vehicle, now));
    }

    private void reallocate(AccessibleBooking booking, Vehicle unavailable, Instant now) {
        replacementFor(booking, unavailable).ifPresentOrElse(
                replacement -> booking.moveTo(replacement, now),
                () -> {
                    booking.cancel(now);
                    bookingPayments.refundAfterCommit(booking);
                });
    }

    /**
     * The first vehicle of the same type at the booking's pick-up hub that is bookable (BR4) and
     * free for the booking's window (BR21). It is read with an optimistic lock, so a concurrent
     * booking of the same vehicle cannot also succeed.
     */
    private Optional<Vehicle> replacementFor(AccessibleBooking booking, Vehicle unavailable) {
        return vehicleRepository
                .findReplacements(booking.getPickupStation(), unavailable.getType(),
                        BatteryRules.MIN_BATTERY_LEVEL, unavailable)
                .stream()
                .filter(candidate -> !bookingRepository.existsOverlapping(candidate,
                        AccessibleBookingService.HOLDING, booking.getStartsAt(),
                        booking.getEndsAt()))
                .findFirst()
                .map(candidate -> vehicleRepository.findLockedByCode(candidate.getCode())
                        .orElseThrow());
    }
}
