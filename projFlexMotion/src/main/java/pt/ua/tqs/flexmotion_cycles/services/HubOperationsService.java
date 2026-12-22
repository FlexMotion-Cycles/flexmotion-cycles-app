package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationRefusedException;

/** What hub technicians do with the accessible bookings of their hubs (US-18, US-19). */
@Service
public class HubOperationsService {

    private static final Comparator<HubAgendaEntry> AGENDA_ORDER =
            Comparator.comparing(HubAgendaEntry::time).thenComparing(HubAgendaEntry::kind);

    private final AccessibleBookingRepository bookingRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketService maintenanceTickets;
    private final BookingReallocationService reallocation;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final VehicleUnavailability unavailability;
    private final AccessibleBookingProperties properties;
    private final Clock clock;

    public HubOperationsService(AccessibleBookingRepository bookingRepository,
            VehicleRepository vehicleRepository, MaintenanceTicketService maintenanceTickets,
            BookingReallocationService reallocation,
            MaintenanceTicketRepository maintenanceTicketRepository,
            BatterySwapTaskRepository batterySwapTaskRepository,
            VehicleUnavailability unavailability, AccessibleBookingProperties properties,
            Clock clock) {
        this.bookingRepository = bookingRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTickets = maintenanceTickets;
        this.reallocation = reallocation;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.unavailability = unavailability;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Today's agenda at every hub the technician staffs, earliest first: the confirmed bookings
     * picked up there today and the bookings in progress due back there, overdue ones included
     * until their return is recorded. A pick-up is overdue once its passenger can be marked as
     * no-show (BR22). "Today" is the day in the bookings' time zone.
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
                .map(booking -> HubAgendaEntry.pickUp(booking,
                        !now.isBefore(noShowFrom(booking))));   
        Stream<HubAgendaEntry> returns = bookingRepository
                .findDueBackAtHubsOf(technicianEmail, BookingStatus.IN_PROGRESS, dayEnd)
                .stream()
                .map(booking -> HubAgendaEntry.returnOf(booking, now));
        return Stream.concat(pickUps, returns).sorted(AGENDA_ORDER).toList();
    }

    /**
     * Records the hand-over of a confirmed booking: only by a technician of its pick-up hub and
     * only on the booking's day. The vehicle leaves its dock (AVAILABLE → IN_USE) in the same
     * transaction, with optimistic locking on the vehicle and on the booking. A vehicle that is
     * not AVAILABLE, for example still out on a late booking, cannot be handed over.
     */
    @Transactional
    public AccessibleBooking start(String technicianEmail, Long bookingId) {
        AccessibleBooking booking = bookingRepository.findWithPassengerById(bookingId)
                .orElseThrow(() -> new AccessibleBookingNotFoundException(bookingId));
        requireStaffed(booking.getPickupStation(), technicianEmail, bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new HubOperationRefusedException(
                    "Booking " + bookingId + " is " + booking.getStatus() + ", not CONFIRMED");
        }
        Instant now = clock.instant();
        ZoneId zone = properties.timeZone();
        LocalDate bookingDay = LocalDate.ofInstant(booking.getStartsAt(), zone);
        if (!bookingDay.equals(LocalDate.ofInstant(now, zone))) {
            throw new HubOperationRefusedException(
                    "Booking " + bookingId + " is for " + bookingDay + ", not today");
        }
        Vehicle vehicle = booking.getVehicle();
        if (vehicle.getState() != VehicleState.AVAILABLE) {
            throw new HubOperationRefusedException("Vehicle " + vehicle.getCode() + " is "
                    + vehicle.getState() + ", so it cannot be handed over");
        }
        vehicleRepository.lockForChange(vehicle).startUse();
        booking.start(now);
        return booking;
    }

    /**
     * Records the return of a booking in progress: only by a technician of its return hub. The
     * actual time is kept even when it is late. The vehicle docks at the return hub (IN_USE →
     * AVAILABLE) in the same transaction, with optimistic locking. BR23: a late return moves or
     * cancels the next bookings that should have started while the vehicle was out. A FAULTY
     * vehicle then gets a staff ticket, which moves it to MAINTENANCE and reallocates its later
     * bookings too. So does a ticket or a battery-swap task opened while it was in use.
     *
     * @param note what the technician found, for the ticket of a faulty vehicle; optional
     */
    @Transactional
    public AccessibleBooking recordReturn(String technicianEmail, Long bookingId,
            ReturnCondition condition, String note) {
        AccessibleBooking booking = bookingRepository.findWithPassengerById(bookingId)
                .orElseThrow(() -> new AccessibleBookingNotFoundException(bookingId));
        Station returnHub = booking.getReturnStation();
        requireStaffed(returnHub, technicianEmail, bookingId);
        if (booking.getStatus() != BookingStatus.IN_PROGRESS) {
            throw new HubOperationRefusedException(
                    "Booking " + bookingId + " is " + booking.getStatus() + ", not IN_PROGRESS");
        }
        Vehicle vehicle = booking.getVehicle();
        vehicleRepository.lockForChange(vehicle).endUse(returnHub);
        booking.complete(clock.instant(), condition);
        reallocation.reallocateAfterLateReturn(booking);
        if (condition == ReturnCondition.FAULTY) {
            maintenanceTickets.openByStaff(vehicle.getCode(), faultDescription(bookingId, note));
        } else if (needsMaintenance(vehicle)) {
            unavailability.moveToMaintenance(vehicle);
        }
        return booking;
    }

    /** Opened while the vehicle was in use: a maintenance ticket or a battery swap (BR15). */
    private boolean needsMaintenance(Vehicle vehicle) {
        return maintenanceTicketRepository.existsByVehicleAndStatus(vehicle, TicketStatus.OPEN)
                || batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN);
    }

    /**
     * BR22: marks a confirmed booking as no-show, only by a technician of its pick-up hub and
     * only once the no-show wait after the booked start has passed: with a 30-minute wait, a
     * 10:00 booking is refused at 10:29:59 and accepted at 10:30:00. The vehicle is released:
     * it stays AVAILABLE at the hub and the booking no longer holds it (BR21), so its window
     * can be booked again. The fixed price is not refunded.
     */
    @Transactional
    public AccessibleBooking markNoShow(String technicianEmail, Long bookingId) {
        AccessibleBooking booking = bookingRepository.findWithPassengerById(bookingId)
                .orElseThrow(() -> new AccessibleBookingNotFoundException(bookingId));
        requireStaffed(booking.getPickupStation(), technicianEmail, bookingId);
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new HubOperationRefusedException(
                    "Booking " + bookingId + " is " + booking.getStatus() + ", not CONFIRMED");
        }
        Instant noShowFrom = noShowFrom(booking);
        if (clock.instant().isBefore(noShowFrom)) {
            throw new HubOperationRefusedException("Booking " + bookingId
                    + " can be marked as no-show from "
                    + LocalTime.ofInstant(noShowFrom, properties.timeZone()));
        }
        booking.markNoShow();
        return booking;
    }

    /** BR22: when a passenger who has not arrived can be marked as no-show. */
    private Instant noShowFrom(AccessibleBooking booking) {
        return booking.getStartsAt().plus(properties.noShowWait());
    }

    private static String faultDescription(Long bookingId, String note) {
        String description = "Faulty at the return of booking " + bookingId;
        return note == null || note.isBlank() ? description : description + ": " + note.strip();
    }

    private static void requireStaffed(Station hub, String technicianEmail, Long bookingId) {
        if (!hub.isStaffedBy(technicianEmail)) {
            throw new HubOperationForbiddenException(bookingId, hub.getName());
        }
    }
}