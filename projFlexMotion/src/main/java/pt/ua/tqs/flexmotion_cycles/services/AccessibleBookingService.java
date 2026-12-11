package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Passenger;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PassengerDataForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;

/**
 * Bookings of accessible vehicles for a day and time, from one hub to another (US-16), for a
 * passenger with support needs (US-17).
 */
@Service
public class AccessibleBookingService {

    /** BR21: bookings that still hold the vehicle; finished or cancelled ones do not. */
    private static final Set<BookingStatus> HOLDING =
            Set.of(BookingStatus.CONFIRMED, BookingStatus.IN_PROGRESS);

    private final AccessibleBookingRepository bookingRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final AccountService accountService;
    private final PendingPaymentService pendingPayments;
    private final AccessibleBookingPaymentService bookingPayments;
    private final AccessibleBookingProperties properties;
    private final RulesOfUseService rulesOfUse;
    private final SupportNeedService supportNeeds;
    private final Clock clock;

    public AccessibleBookingService(AccessibleBookingRepository bookingRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            AccountService accountService, PendingPaymentService pendingPayments,
            AccessibleBookingPaymentService bookingPayments,
            AccessibleBookingProperties properties, RulesOfUseService rulesOfUse,
            SupportNeedService supportNeeds, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.accountService = accountService;
        this.pendingPayments = pendingPayments;
        this.bookingPayments = bookingPayments;
        this.properties = properties;
        this.rulesOfUse = rulesOfUse;
        this.supportNeeds = supportNeeds;
        this.clock = clock;
    }

    /**
     * Books the vehicle on {@code day} from {@code start} to {@code end}, local times of the
     * configured time zone, picking it up at its hub and returning it at the given hub. The
     * user needs a verified email and a linked card (BR2) and no pending payment (BR8). BR20:
     * the start is within the pick-up hub's technician hours, the end within the return hub's,
     * and the booking lasts at most the maximum trip duration in force when it is booked
     * (BR18). BR21: it does not overlap
     * another booking of the vehicle. BR19: it names the passenger and at least one support
     * need, and one of them gives access to the vehicle's type. The fixed price is charged to
     * the linked card; if it is declined, the booking is rolled back.
     */
    @Transactional
    public AccessibleBooking book(String username, String vehicleCode, Long returnStationId,
            LocalDate day, LocalTime start, LocalTime end, PassengerDetails passenger) {
        accountService.requireVerifiedEmail(username);
        accountService.requireNotBanned(username);
        pendingPayments.requireNoPendingPayment(username);
        PaymentMethod card = bookingPayments.requireCard(username);
        Vehicle vehicle = vehicleRepository.findLockedByCode(vehicleCode)
                .orElseThrow(() -> new VehicleNotFoundException(vehicleCode));
        requireBookable(vehicle);
        Station pickUpHub = requireAccessibleHub(vehicle.getStation(),
                "Vehicle " + vehicleCode + " is not at an accessible hub");
        Station returnHub = requireAccessibleHub(stationRepository.findById(returnStationId)
                .orElseThrow(() -> new StationNotFoundException(returnStationId)),
                "Station " + returnStationId + " is not an accessible hub");

        Instant now = clock.instant();
        Instant startsAt = day.atTime(start).atZone(properties.timeZone()).toInstant();
        Instant endsAt = day.atTime(end).atZone(properties.timeZone()).toInstant();
        requireWindow(startsAt, endsAt, now);
        requireTechnicianHours(start, pickUpHub, "start within the pick-up hub's");
        requireTechnicianHours(end, returnHub, "end within the return hub's");
        requireNoOverlap(vehicle, startsAt, endsAt);
        Set<SupportNeed> needs =
                supportNeeds.requireAccessTo(vehicle.getType(), passenger.supportNeedIds());
        AccessibleBooking booking = bookingRepository.save(new AccessibleBooking(username,
                vehicle, pickUpHub, returnHub, startsAt, endsAt, properties.price(), now,
                new Passenger(passenger.name(), passenger.usesWheelchair(), needs,
                        passenger.notes())));
        bookingPayments.chargePrice(booking, card);
        return booking;
    }

    /** A booking of its owner only, with its vehicle and hubs loaded for the response. */
    @Transactional(readOnly = true)
    public AccessibleBooking findBooking(String username, Long bookingId) {
        return bookingRepository.findByIdAndUsername(bookingId, username)
                .orElseThrow(() -> new AccessibleBookingNotFoundException(bookingId));
    }

    /**
     * A booking with its passenger data, for a technician of its pick-up or return hub only:
     * support needs are health data (US-17).
     *
     * @throws AccessibleBookingNotFoundException if the booking does not exist
     * @throws PassengerDataForbiddenException if the account staffs neither hub
     */
    @Transactional(readOnly = true)
    public AccessibleBooking findForTechnician(String technicianEmail, Long bookingId) {
        AccessibleBooking booking = bookingRepository.findWithPassengerById(bookingId)
                .orElseThrow(() -> new AccessibleBookingNotFoundException(bookingId));
        if (!booking.isStaffedBy(technicianEmail)) {
            throw new PassengerDataForbiddenException(bookingId);
        }
        return booking;
    }

    /** BR19: only accessible vehicles, and only one that is AVAILABLE with no open ticket. */
    private void requireBookable(Vehicle vehicle) {
        if (!vehicle.getType().isAccessible()) {
            throw new AccessibleBookingRefusedException(
                    "Vehicle " + vehicle.getCode() + " is not an accessible vehicle");
        }
        if (vehicle.getStatus() != VehicleStatus.AVAILABLE || hasOpenTicket(vehicle)) {
            throw new AccessibleBookingRefusedException(
                    "Vehicle " + vehicle.getCode() + " cannot be booked");
        }
    }

    private boolean hasOpenTicket(Vehicle vehicle) {
        return maintenanceTicketRepository.existsByVehicleAndStatus(vehicle, TicketStatus.OPEN);
    }

    /** Pick-up and return stations must both be accessible hubs (US-16). */
    private static Station requireAccessibleHub(Station station, String refusal) {
        if (station == null || station.getType() != StationType.ACCESSIBLE) {
            throw new AccessibleBookingRefusedException(refusal);
        }
        return station;
    }

    /**
     * Starts in the future, ends after it starts and lasts at most the maximum trip duration in
     * force when it is booked (BR20, BR18).
     */
    private void requireWindow(Instant startsAt, Instant endsAt, Instant now) {
        if (!endsAt.isAfter(startsAt)) {
            throw new AccessibleBookingRefusedException("A booking must end after it starts");
        }
        if (!startsAt.isAfter(now)) {
            throw new AccessibleBookingRefusedException("A booking must start in the future");
        }
        int maxMinutes = rulesOfUse.maxTripMinutesAt(now);
        if (Duration.between(startsAt, endsAt).compareTo(Duration.ofMinutes(maxMinutes)) > 0) {
            throw new AccessibleBookingRefusedException(
                    "A booking cannot last more than " + maxMinutes + " minutes");
        }
    }

    /** BR20: 9:00 and 18:00 are within technician hours of 9:00-18:00; 8:59 and 18:01 are not. */
    private static void requireTechnicianHours(LocalTime time, Station hub, String rule) {
        if (time.isBefore(hub.getTechnicianFrom()) || time.isAfter(hub.getTechnicianTo())) {
            throw new AccessibleBookingRefusedException("A booking must " + rule
                    + " technician hours (" + hub.getTechnicianFrom() + "-"
                    + hub.getTechnicianTo() + ")");
        }
    }

    /**
     * BR21: refuses a window that shares time with another booking of the vehicle. Two
     * concurrent requests are kept apart by the vehicle's optimistic lock (findLockedByCode).
     */
    private void requireNoOverlap(Vehicle vehicle, Instant startsAt, Instant endsAt) {
        if (bookingRepository.existsOverlapping(vehicle, HOLDING, startsAt, endsAt)) {
            throw new AccessibleBookingRefusedException("Vehicle " + vehicle.getCode()
                    + " is already booked at that time");
        }
    }
}
