package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;

/**
 * US-13: the end user's trip in progress, past trips, reservations and accessible bookings, and
 * what is owed. Until notifications exist, this is where a booking moved or cancelled because
 * its vehicle became unavailable is shown (BR23).
 */
@Service
public class UserDashboardService {

    /** Nothing owed or fined, at the money scale shown everywhere (0.00). */
    private static final BigDecimal NO_AMOUNT = new BigDecimal("0.00");

    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final AccessibleBookingRepository accessibleBookingRepository;
    private final PaymentRepository paymentRepository;
    private final TripCostCalculator costCalculator;
    private final Clock clock;

    public UserDashboardService(TripRepository tripRepository,
            ReservationRepository reservationRepository,
            AccessibleBookingRepository accessibleBookingRepository,
            PaymentRepository paymentRepository, TripCostCalculator costCalculator, Clock clock) {
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.accessibleBookingRepository = accessibleBookingRepository;
        this.paymentRepository = paymentRepository;
        this.costCalculator = costCalculator;
        this.clock = clock;
    }

    /**
     * The user's trip in progress with its cost at this moment (BR7: time counts from the lock
     * opening), no cost while the lock has not opened yet, and its parking fine (BR10).
     */
    @Transactional(readOnly = true)
    public Optional<ActiveTripSummary> activeTrip(String username) {
        return tripRepository
                .findFirstByUsernameAndStatusInOrderByRequestedAtDesc(username,
                        ConventionalUseRules.TRIP_IN_PROGRESS)
                .map(trip -> new ActiveTripSummary(trip, runningCostOf(trip), finesOf(trip)));
    }

    /** The user's ended trips, newest first, with deposit, fines and the amount still owed. */
    @Transactional(readOnly = true)
    public List<PastTripSummary> pastTrips(String username) {
        Map<Long, List<Payment>> paymentsByTrip = paymentRepository.findByTripUsername(username)
                .stream()
                .collect(Collectors.groupingBy(payment -> payment.getTrip().getId()));
        return tripRepository.findByUsernameAndStatusOrderByEndedAtDesc(username, TripStatus.ENDED)
                .stream()
                .map(trip -> pastTripOf(trip, paymentsByTrip.getOrDefault(trip.getId(), List.of())))
                .toList();
    }

    /** All the user's reservations, newest first, with the fee still owed (BR6, BR8). */
    @Transactional(readOnly = true)
    public List<ReservationSummary> reservations(String username) {
        Map<Long, List<Payment>> paymentsByReservation = paymentRepository
                .findByReservationUsername(username).stream()
                .collect(Collectors.groupingBy(payment -> payment.getReservation().getId()));
        return reservationRepository.findByUsernameOrderByCreatedAtDesc(username).stream()
                .map(reservation -> new ReservationSummary(reservation, pendingOf(
                        paymentsByReservation.getOrDefault(reservation.getId(), List.of()))))
                .toList();
    }

    /** The user's accessible bookings, latest first, each with the status of its payment. */
    @Transactional(readOnly = true)
    public List<AccessibleBookingSummary> accessibleBookings(String username) {
        Map<Long, PaymentStatus> paymentByBooking = paymentRepository
                .findByAccessibleBookingUsername(username).stream()
                .collect(Collectors.toMap(payment -> payment.getAccessibleBooking().getId(),
                        Payment::getStatus));
        return accessibleBookingRepository.findByUsernameOrderByStartsAtDesc(username).stream()
                .map(booking -> new AccessibleBookingSummary(booking,
                        paymentByBooking.get(booking.getId())))
                .toList();
    }

    /** BR7: started minutes since the lock opened; a clock behind the opening counts as zero. */
    private TripCost runningCostOf(Trip trip) {
        if (trip.getStartedAt() == null) {
            return null;
        }
        Duration elapsed = Duration.between(trip.getStartedAt(), clock.instant());
        return costCalculator.calculate(elapsed.isNegative() ? Duration.ZERO : elapsed,
                trip.reservationFeeDue(), trip.getMaxTripMinutes());
    }

    /** BR10: the improper parking fine of a trip in progress, charged or still pending. */
    private BigDecimal finesOf(Trip trip) {
        return paymentRepository.findByTripAndType(trip, PaymentType.FINE)
                .map(Payment::getAmount)
                .orElse(NO_AMOUNT);
    }

    private static PastTripSummary pastTripOf(Trip trip, List<Payment> payments) {
        Payment deposit = payments.stream()
                .filter(payment -> payment.getType() == PaymentType.DEPOSIT)
                .findFirst()
                .orElse(null);
        BigDecimal fines = sumOf(payments, payment -> payment.getType() == PaymentType.FINE);
        return new PastTripSummary(trip, deposit, fines, pendingOf(payments));
    }

    /** BR8: a DECLINED payment is still owed until the user settles it. */
    private static BigDecimal pendingOf(List<Payment> payments) {
        return sumOf(payments, payment -> payment.getStatus() == PaymentStatus.DECLINED);
    }

    private static BigDecimal sumOf(List<Payment> payments, Predicate<Payment> filter) {
        return payments.stream()
                .filter(filter)
                .map(Payment::getAmount)
                .reduce(NO_AMOUNT, BigDecimal::add);
    }
}
