package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;

public record MaintenanceTicketDto(Long id, String vehicleCode, TicketOrigin origin,
        String description, TicketStatus status, Instant openedAt, Instant deadline,
        String technician, String liableUser, BigDecimal repairCost) {

    public static MaintenanceTicketDto from(MaintenanceTicket ticket) {
        return new MaintenanceTicketDto(ticket.getId(), ticket.getVehicle().getCode(),
                ticket.getOrigin(), ticket.getDescription(), ticket.getStatus(),
                ticket.getOpenedAt(), ticket.getDeadline(),
                ticket.getTechnician() == null ? null : ticket.getTechnician().getEmail(),
                ticket.getLiableUser() == null ? null : ticket.getLiableUser().getEmail(),
                ticket.getRepairCost());
    }
}