package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.ReservationStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;

/**
 * BR23: when a vehicle becomes unavailable, its reservation and each of its bookings move to
 * another vehicle of the same type at the same station. If there is none, a reservation is
 * cancelled without its fee and a booking is cancelled and its price refunded.
 */
@Service
public class BookingReallocationService {

    private final AccessibleBookingRepository bookingRepository;
    private final ReservationRepository reservationRepository;
    private final VehicleRepository vehicleRepository;
    private final AccessibleBookingPaymentService bookingPayments;
    private final ReservationService reservationService;
    private final ConventionalVehicleEligibility eligibility;
    private final Clock clock;
    private final VehicleLifecycle lifecycle = new VehicleLifecycle();

    public BookingReallocationService(AccessibleBookingRepository bookingRepository,
            ReservationRepository reservationRepository, VehicleRepository vehicleRepository,
            AccessibleBookingPaymentService bookingPayments,
            ReservationService reservationService, ConventionalVehicleEligibility eligibility,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.reservationRepository = reservationRepository;
        this.vehicleRepository = vehicleRepository;
        this.bookingPayments = bookingPayments;
        this.reservationService = reservationService;
        this.eligibility = eligibility;
        this.clock = clock;
    }

    /**
     * BR23 after a late return (US-18): the vehicle's confirmed bookings that should have
     * started while it was still out, from the end of the late booking until its actual return,
     * move to another vehicle of the same type at their pick-up hub, or are cancelled and
     * refunded. A booking that starts exactly when the vehicle is returned keeps it. Runs in the
     * caller's transaction; a return on time changes nothing.
     */
    @Transactional
    public void reallocateAfterLateReturn(AccessibleBooking returned) {
        if (!returned.isLate()) {
            return;
        }
        Vehicle vehicle = returned.getVehicle();
        Instant returnedAt = returned.getReturnedAt();
        bookingRepository
                .findStartingBetween(vehicle, BookingStatus.CONFIRMED, returned.getEndsAt(),
                        returnedAt)
                .forEach(booking -> reallocate(booking, vehicle, returnedAt));
    }

    /**
     * Runs in the transaction that makes the vehicle unavailable: both commit or neither. A
     * reserved vehicle is released here (RESERVED → AVAILABLE), so the caller can then move it
     * to MAINTENANCE.
     */
    @EventListener
    @Transactional
    public void onVehicleUnavailable(VehicleUnavailableEvent event) {
        Vehicle vehicle = event.vehicle();
        Instant now = clock.instant();
        reservationRepository.findByVehicleAndStatus(vehicle, ReservationStatus.ACTIVE)
                .ifPresent(reservation -> reallocate(reservation, vehicle, now));
        bookingRepository
                .findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(vehicle,
                        BookingStatus.CONFIRMED, now)
                .forEach(booking -> reallocate(booking, vehicle, now));
    }

    /**
     * BR23 with BR5: the reservation keeps its time limit on another e-bike, or is cancelled.
     * Once the time limit has passed it expires as usual and its fee is due (BR6).
     */
    private void reallocate(Reservation reservation, Vehicle unavailable, Instant now) {
        if (reservation.isDueAt(now)) {
            reservationService.expireIfDue(reservation.getId());
            return;
        }
        Optional<Vehicle> replacement = conventionalReplacementFor(unavailable);
        lifecycle.apply(unavailable, VehicleState.AVAILABLE);
        replacement.ifPresentOrElse(
                vehicle -> {
                    reservation.moveTo(vehicle, now);
                    lifecycle.apply(vehicle, VehicleState.RESERVED);
                },
                () -> reservation.cancel(now));
    }

    private void reallocate(AccessibleBooking booking, Vehicle unavailable, Instant now) {
        replacementFor(booking, unavailable).ifPresentOrElse(
                replacement -> booking.moveTo(replacement, now),
                () -> {
                    booking.cancel(now);
                    bookingPayments.refundAfterCommit(booking);
                });
    }

    /** The first e-bike of the same type at the same station that can be reserved (BR4). */
    private Optional<Vehicle> conventionalReplacementFor(Vehicle unavailable) {
        return vehicleRepository
                .findReplacements(unavailable.getStation(), unavailable.getType(),
                        BatteryRules.MIN_BATTERY_LEVEL, unavailable)
                .stream()
                .filter(eligibility::isEligible)
                .findFirst()
                .map(this::locked);
    }

    /**
     * The first vehicle of the same type at the booking's pick-up hub that is bookable (BR4) and
     * free for the booking's window (BR21).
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
                .map(this::locked);
    }

    /**
     * Locked so a concurrent reservation or booking of it fails (optimistic locking). The
     * candidate is already loaded by the search, so a query with a lock mode would not lock it.
     */
    private Vehicle locked(Vehicle candidate) {
        return vehicleRepository.lockForChange(candidate);
    }
}
