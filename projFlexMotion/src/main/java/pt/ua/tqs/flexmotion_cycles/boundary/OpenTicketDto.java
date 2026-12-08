package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.services.OpenTicketSummary;

public record OpenTicketDto(Long id, String vehicleCode, TicketOrigin origin, Instant openedAt,
        Instant deadline, String technician, boolean slaAlert) {

    static OpenTicketDto from(OpenTicketSummary summary) {
        MaintenanceTicket ticket = summary.ticket();
        return new OpenTicketDto(ticket.getId(), ticket.getVehicle().getCode(),
                ticket.getOrigin(), ticket.getOpenedAt(), ticket.getDeadline(),
                ticket.getTechnician() == null ? null : ticket.getTechnician().getEmail(),
                summary.slaAlert());
    }
}