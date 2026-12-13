package pt.ua.tqs.flexmotion_cycles.data;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** The payment of this type for the user's trip on the vehicle (e.g. its deposit, BR16). */
    Optional<Payment> findByTypeAndTripUsernameAndTripVehicleCode(PaymentType type,
            String username, String vehicleCode);

    /** Whether the user has a payment of this type in this state (e.g. a deposit still held). */
    boolean existsByTypeAndStatusAndTripUsername(PaymentType type, PaymentStatus status,
            String username);

    /** The payment of this type for one trip (e.g. the deposit to release or capture, BR16). */
    Optional<Payment> findByTripAndType(Trip trip, PaymentType type);

    /** What was paid for an accessible booking (BR20), to give it back if it is cancelled. */
    Optional<Payment> findByAccessibleBookingAndType(AccessibleBooking booking, PaymentType type);

    /** BR8: whether the user owes a payment in this state (DECLINED = pending), of any type. */
    boolean existsByStatusAndPaymentMethodUsername(PaymentStatus status, String username);

    /** The user's payments in this state, oldest first (e.g. the pending ones to settle). */
    List<Payment> findByStatusAndPaymentMethodUsernameOrderByCreatedAtAsc(PaymentStatus status,
            String username);

    /** A payment of the user's; another user's is not found, like an unknown one. */
    Optional<Payment> findByIdAndPaymentMethodUsername(Long id, String username);

    /** All the payments of the user's trips (deposit, charge, fines), for the US-13 breakdown. */
    List<Payment> findByTripUsername(String username);

    /** All the payments of the user's reservations (fees of expired ones, BR6), for US-13. */
    List<Payment> findByReservationUsername(String username);

    /** The payments of the user's accessible bookings (BR20), refunded or not (BR23). */
    List<Payment> findByAccessibleBookingUsername(String username);
}
