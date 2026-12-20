package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {

    boolean existsByVehicleAndStatus(Vehicle vehicle, TicketStatus status);

    @EntityGraph(attributePaths = {"vehicle", "technician"})
    Optional<MaintenanceTicket> findWithVehicleAndTechnicianById(Long id);

    boolean existsByVehicleAndOriginAndStatus(Vehicle vehicle, TicketOrigin origin,
            TicketStatus status);

    boolean existsByTripAndOrigin(Trip trip, TicketOrigin origin);

    /** Tickets in the given status, due first first, with vehicle, technician and liable user. */
    @EntityGraph(attributePaths = {"vehicle", "technician", "liableUser"})
    List<MaintenanceTicket> findByStatusOrderByDeadlineAscIdAsc(TicketStatus status);

    @Query("""
            SELECT t FROM MaintenanceTicket t
            WHERE t.vehicle.status <> pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus.REMOVED
              AND t.openedAt < :end
              AND (t.closedAt IS NULL OR t.closedAt > :start)
            """)
    List<MaintenanceTicket> findOverlapping(@Param("start") Instant start,
            @Param("end") Instant end);

    List<MaintenanceTicket> findByClosedAtGreaterThanEqualAndClosedAtLessThan(Instant start,
            Instant end);
}