package pt.ua.tqs.flexmotion_cycles.data;

import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {

    boolean existsByVehicleAndStatus(Vehicle vehicle, TicketStatus status);

    @EntityGraph(attributePaths = {"vehicle", "technician"})
    Optional<MaintenanceTicket> findWithVehicleAndTechnicianById(Long id);

    boolean existsByVehicleAndOriginAndStatus(Vehicle vehicle, TicketOrigin origin,
            TicketStatus status);
}
