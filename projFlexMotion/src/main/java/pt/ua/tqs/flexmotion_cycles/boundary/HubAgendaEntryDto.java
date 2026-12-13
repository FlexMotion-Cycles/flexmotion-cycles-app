package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.services.HubAgendaEntry;
import pt.ua.tqs.flexmotion_cycles.services.HubAgendaEntry.Kind;

/** One line of a hub technician's agenda (US-18): a pick-up or an expected return. */
public record HubAgendaEntryDto(Kind kind, Instant time, boolean overdue, HubBookingDto booking) {

    static HubAgendaEntryDto from(HubAgendaEntry entry) {
        return new HubAgendaEntryDto(entry.kind(), entry.time(), entry.overdue(),
                HubBookingDto.from(entry.booking()));
    }
}