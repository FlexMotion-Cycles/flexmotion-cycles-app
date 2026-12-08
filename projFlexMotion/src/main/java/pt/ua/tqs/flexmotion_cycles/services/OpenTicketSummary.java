package pt.ua.tqs.flexmotion_cycles.services;

import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;

/** Read model: an open maintenance ticket and whether it is at SLA risk (BR24). */
public record OpenTicketSummary(MaintenanceTicket ticket, boolean slaAlert) {
}