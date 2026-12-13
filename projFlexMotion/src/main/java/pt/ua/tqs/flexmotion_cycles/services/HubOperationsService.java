package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;

/** What hub technicians do with the accessible bookings of their hubs (US-18). */
@Service
public class HubOperationsService {

    private static final Comparator<HubAgendaEntry> AGENDA_ORDER =
            Comparator.comparing(HubAgendaEntry::time).thenComparing(HubAgendaEntry::kind);

    private final AccessibleBookingRepository bookingRepository;
    private final AccessibleBookingProperties properties;
    private final Clock clock;

    public HubOperationsService(AccessibleBookingRepository bookingRepository,
            AccessibleBookingProperties properties, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Today's agenda at every hub the technician staffs, earliest first: the confirmed bookings
     * picked up there today and the bookings in progress due back there, overdue ones included
     * until their return is recorded. "Today" is the day in the bookings' time zone.
     */
    @Transactional(readOnly = true)
    public List<HubAgendaEntry> agendaFor(String technicianEmail) {
        Instant now = clock.instant();
        ZoneId zone = properties.timeZone();
        LocalDate today = LocalDate.ofInstant(now, zone);
        Instant dayStart = today.atStartOfDay(zone).toInstant();
        Instant dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant();
        Stream<HubAgendaEntry> pickUps = bookingRepository
                .findStartingAtHubsOf(technicianEmail, BookingStatus.CONFIRMED, dayStart, dayEnd)
                .stream()
                .map(HubAgendaEntry::pickUp);
        Stream<HubAgendaEntry> returns = bookingRepository
                .findDueBackAtHubsOf(technicianEmail, BookingStatus.IN_PROGRESS, dayEnd)
                .stream()
                .map(booking -> HubAgendaEntry.returnOf(booking, now));
        return Stream.concat(pickUps, returns).sorted(AGENDA_ORDER).toList();
    }
}