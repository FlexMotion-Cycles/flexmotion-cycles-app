package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public interface TripRepository extends JpaRepository<Trip, Long> {

    boolean existsByVehicleAndStatus(Vehicle vehicle, TripStatus status);

    boolean existsByUsernameAndStatusIn(String username, Collection<TripStatus> statuses);

    Optional<Trip> findByVehicleCodeAndStatus(String vehicleCode, TripStatus status);

    @EntityGraph(attributePaths = {"vehicle", "endStation"})
    Optional<Trip> findByIdAndUsername(Long id, String username);

    /**
     * The user's latest trip in one of these states (e.g. the trip in progress, US-13), with the
     * vehicle and the reservation it fulfils loaded for the running cost.
     */
    @EntityGraph(attributePaths = {"vehicle", "reservation"})
    Optional<Trip> findFirstByUsernameAndStatusInOrderByRequestedAtDesc(String username,
            Collection<TripStatus> statuses);

    /** The user's trips in this state, newest end first (e.g. past trips, US-13). */
    @EntityGraph(attributePaths = {"vehicle", "endStation"})
    List<Trip> findByUsernameAndStatusOrderByEndedAtDesc(String username, TripStatus status);

    Optional<Trip> findFirstByVehicleAndStatusAndEndedAtBeforeOrderByEndedAtDesc(Vehicle vehicle,
            TripStatus status, Instant endedBefore);

    long countByStartedAtGreaterThanEqualAndStartedAtLessThan(Instant start, Instant end);

    @Query("""
            SELECT t FROM Trip t
            WHERE t.startedAt < :end
              AND (t.endedAt IS NULL OR t.endedAt > :start)
            """)
    List<Trip> findStartedOverlapping(@Param("start") Instant start, @Param("end") Instant end);
}
