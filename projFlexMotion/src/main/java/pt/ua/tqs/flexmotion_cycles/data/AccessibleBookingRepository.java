package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public interface AccessibleBookingRepository extends JpaRepository<AccessibleBooking, Long> {

    /**
     * BR21: whether the vehicle has a booking in one of these statuses that shares time with
     * [start, end). Same half-open rule as {@link AccessibleBooking#overlaps}: a booking ending
     * at 12:00 does not overlap one starting at 12:00.
     */
    @Query("""
            SELECT COUNT(b) > 0 FROM AccessibleBooking b
            WHERE b.vehicle = :vehicle
              AND b.status IN :statuses
              AND b.startsAt < :end
              AND :start < b.endsAt
            """)
    boolean existsOverlapping(@Param("vehicle") Vehicle vehicle,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("start") Instant start, @Param("end") Instant end);

    /**
     * BR23: the bookings of a vehicle in this status that end after the given time, earliest
     * first. Bookings that are over or already cancelled are left as they are.
     */
    List<AccessibleBooking> findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(
            Vehicle vehicle, BookingStatus status, Instant now);

    /** A booking of its owner only, with what the response DTO shows loaded. */
    @EntityGraph(attributePaths = {"vehicle", "pickupStation", "returnStation"})
    Optional<AccessibleBooking> findByIdAndUsername(Long id, String username);

    /** The user's bookings, latest first, with what the dashboard shows loaded (US-13). */
    @EntityGraph(attributePaths = {"vehicle", "pickupStation", "returnStation"})
    List<AccessibleBooking> findByUsernameOrderByStartsAtDesc(String username);

    /** A booking with everything its technicians see loaded (US-17). */
    @EntityGraph(attributePaths = {"vehicle", "pickupStation", "returnStation", "supportNeeds"})
    Optional<AccessibleBooking> findWithPassengerById(Long id);

    /**
     * US-18: the bookings in this status picked up at a hub the technician staffs that start in
     * [from, to), with what the hub agenda shows loaded.
     */
    @EntityGraph(attributePaths = {"vehicle", "pickupStation", "returnStation", "supportNeeds"})
    @Query("""
            SELECT b FROM AccessibleBooking b
            JOIN b.pickupStation hub JOIN hub.technicians technician
            WHERE technician.email = :email
              AND b.status = :status
              AND b.startsAt >= :from
              AND b.startsAt < :to
            """)
    List<AccessibleBooking> findStartingAtHubsOf(@Param("email") String email,
            @Param("status") BookingStatus status, @Param("from") Instant from,
            @Param("to") Instant to);

    /**
     * US-18: the bookings in this status due back at a hub the technician staffs before the
     * given time, including overdue ones, with what the hub agenda shows loaded.
     */
    @EntityGraph(attributePaths = {"vehicle", "pickupStation", "returnStation", "supportNeeds"})
    @Query("""
            SELECT b FROM AccessibleBooking b
            JOIN b.returnStation hub JOIN hub.technicians technician
            WHERE technician.email = :email
              AND b.status = :status
              AND b.endsAt < :before
            """)
    List<AccessibleBooking> findDueBackAtHubsOf(@Param("email") String email,
            @Param("status") BookingStatus status, @Param("before") Instant before);

    /**
     * US-18 with BR23: the bookings of a vehicle in this status that start in [from, to),
     * earliest first. A booking starting at {@code to} itself is not included.
     */
    @Query("""
            SELECT b FROM AccessibleBooking b
            WHERE b.vehicle = :vehicle
              AND b.status = :status
              AND b.startsAt >= :from
              AND b.startsAt < :to
            ORDER BY b.startsAt
            """)
    List<AccessibleBooking> findStartingBetween(@Param("vehicle") Vehicle vehicle,
            @Param("status") BookingStatus status, @Param("from") Instant from,
            @Param("to") Instant to);

    long countByStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNotIn(Instant start,
            Instant end, Collection<BookingStatus> excluded);

    @Query("""
            SELECT b FROM AccessibleBooking b
            WHERE b.status NOT IN :excluded
              AND b.startsAt < :end
              AND :start < b.endsAt
            """)
    List<AccessibleBooking> findOverlapping(@Param("excluded") Collection<BookingStatus> excluded,
            @Param("start") Instant start, @Param("end") Instant end);
}
