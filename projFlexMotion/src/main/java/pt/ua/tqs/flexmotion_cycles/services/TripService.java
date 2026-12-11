package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.TripProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.ports.LockClosedEvent;
import pt.ua.tqs.flexmotion_cycles.ports.LockOpenedEvent;
import pt.ua.tqs.flexmotion_cycles.ports.TelemetryPort;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TripNotFoundException;

@Service
public class TripService {

    private final VehicleRepository vehicleRepository;
    private final ConventionalVehicleEligibility eligibility;
    private final ReservationService reservationService;
    private final TripRepository tripRepository;
    private final StationRepository stationRepository;
    private final TelemetryPort telemetryPort;
    private final TripCostCalculator costCalculator;
    private final TripProperties tripProperties;
    private final Clock clock;
    private final DepositService depositService;
    private final AccountService accountService;
    private final TripPaymentService tripPayments;
    private final PendingPaymentService pendingPayments;
    private final RulesOfUseService rulesOfUse;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final VehicleLifecycle lifecycle = new VehicleLifecycle();

    public TripService(VehicleRepository vehicleRepository,
            ConventionalVehicleEligibility eligibility, ReservationService reservationService,
            TripRepository tripRepository, StationRepository stationRepository,
            TelemetryPort telemetryPort, TripCostCalculator costCalculator,
            TripProperties tripProperties, Clock clock, DepositService depositService,
            AccountService accountService, TripPaymentService tripPayments,
            PendingPaymentService pendingPayments, RulesOfUseService rulesOfUse,
            BatterySwapTaskRepository batterySwapTaskRepository) {
        this.vehicleRepository = vehicleRepository;
        this.eligibility = eligibility;
        this.reservationService = reservationService;
        this.tripRepository = tripRepository;
        this.stationRepository = stationRepository;
        this.telemetryPort = telemetryPort;
        this.costCalculator = costCalculator;
        this.tripProperties = tripProperties;
        this.clock = clock;
        this.depositService = depositService;
        this.accountService = accountService;
        this.tripPayments = tripPayments;
        this.pendingPayments = pendingPayments;
        this.rulesOfUse = rulesOfUse;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
    }

    /**
     * Unlock for immediate use or of the user's reserved vehicle (BR5): requires a verified
     * email (BR2), checks the vehicle rules, refuses a user with a pending payment (BR8),
     * requires a linked card (BR2), records the request, authorizes the deposit (BR16) and only
     * then sends the unlock command, so the vehicle never opens on a refused trip.
     * The trip only starts when the lock opens (BR7).
     */
    @Transactional
    public Trip requestUnlock(String username, String vehicleCode) {
        accountService.requireVerifiedEmail(username);
        accountService.requireNotBanned(username);
        Vehicle vehicle = vehicleRepository.findLockedByCode(vehicleCode)
                .orElseThrow(() -> new VehicleNotFoundException(vehicleCode));
        if (tripRepository.existsByUsernameAndStatusIn(username, ConventionalUseRules.TRIP_IN_PROGRESS)) {
            throw new UnlockRefusedException("User already has a trip in progress");
        }
        pendingPayments.requireNoPendingPayment(username);
        Instant now = clock.instant();
        Optional<Reservation> reservation = reservationService.fulfilForUnlock(username, vehicle, now);
        if (reservation.isEmpty() && !eligibility.isEligible(vehicle)) {
            throw new UnlockRefusedException("Vehicle " + vehicleCode + " cannot be unlocked");
        }
        PaymentMethod card = depositService.requireDefaultCard(username);
        Trip trip = tripRepository.save(new Trip(username, vehicle, now, reservation.orElse(null)));
        depositService.authorizeDeposit(trip, card);
        telemetryPort.sendUnlockCommand(vehicleCode);
        return trip;
    }

    /** The user's own trip, with its cost once it has ended (US-10). */
    @Transactional(readOnly = true)
    public Trip findTrip(String username, Long tripId) {
        return tripRepository.findByIdAndUsername(tripId, username).orElseThrow(() -> new TripNotFoundException(tripId));
    }

    /**
     * Telemetry: the lock opened, so the vehicle is IN_USE and the trip starts (BR7) under the
     * maximum trip duration in force at that moment (BR18).
     */
    @EventListener
    @Transactional
    public void onLockOpened(LockOpenedEvent event) {
        // A lock opening without a pending unlock (e.g. by a technician) is not a trip.
        tripRepository
                .findByVehicleCodeAndStatus(event.vehicleCode(), TripStatus.UNLOCK_REQUESTED)
                .ifPresent(trip -> {
                    trip.getVehicle().startUse();
                    trip.start(event.openedAt(),
                            rulesOfUse.maxTripMinutesAt(event.openedAt()));
                });
    }

    /**
     * Telemetry: the lock closed. At an official dock the trip ends with its cost, which is
     * charged at once (BR8), and the vehicle is AVAILABLE there; anywhere else the trip keeps
     * running and being charged (BR9).
     */
    @EventListener
    @Transactional
    public void onLockClosed(LockClosedEvent event) {
        // No active trip (repeated reading, technician, trip already ended): nothing to end.
        tripRepository.findByVehicleCodeAndStatus(event.vehicleCode(), TripStatus.ACTIVE)
                .ifPresent(trip -> dockAt(event.position())
                        .ifPresent(dock -> endTrip(trip, dock, event.closedAt())));
    }

    /** BR7: time runs from the lock opening until the lock closes, as reported by telemetry. */
    private void endTrip(Trip trip, Station dock, Instant closedAt) {
        TripCost cost = costCalculator.calculate(
                Duration.between(trip.getStartedAt(), closedAt), trip.reservationFeeDue(),
                trip.getMaxTripMinutes());
        trip.end(closedAt, dock, cost);
        Vehicle vehicle = trip.getVehicle();
        vehicle.endUse(dock);
        // BR15: a vehicle whose battery dropped below the critical level during the trip.
        if (batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN)) {
            lifecycle.apply(vehicle, VehicleState.MAINTENANCE);
        }
        tripPayments.chargeTrip(trip);
    }

    /** BR9: an official dock is a conventional station within the dock radius; closest wins. */
    private Optional<Station> dockAt(GeoPoint position) {
        return stationRepository.findByType(StationType.CONVENTIONAL).stream()
                .filter(station -> distance(station, position) <= tripProperties.dockRadiusMeters())
                .min(Comparator.comparingDouble(station -> distance(station, position)));
    }

    private static double distance(Station station, GeoPoint position) {
        return station.getLocation().distanceMetersTo(position);
    }
}
