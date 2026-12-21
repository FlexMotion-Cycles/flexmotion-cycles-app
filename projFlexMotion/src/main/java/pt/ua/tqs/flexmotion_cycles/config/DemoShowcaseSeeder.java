package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BatterySwapTask;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Passenger;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Reservation;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TripCostCalculator;

/**
 * Activity for the final presentation, in the "demo" profile only, so every dashboard has data
 * without filling a form. It comes in two parts, each created once:
 * <ul>
 *   <li>the history, at start-up: more stations, vehicles and riders, the trips, reservations,
 *       bookings, tickets and battery-swap tasks of the last 7 days, and the accessible
 *       bookings of the presentation day ({@link DemoShowcaseProperties});</li>
 *   <li>the activity in progress, at {@code liveAt} on the presentation day (or at start-up, if
 *       that time has passed): active trips, a booking in progress and a late one, open tickets,
 *       open battery-swap tasks and a removed vehicle. Created at that time, it looks recent
 *       during the presentation without a deploy on the day.</li>
 * </ul>
 * It runs after {@link DemoDataSeeder}. The history exists once {@link #MARKER_STATION} does;
 * the activity in progress exists once {@link #REMOVED_VEHICLE} is REMOVED, a final state.
 * All data is synthetic.
 */
@Component
@Profile(DemoProperties.PROFILE)
public class DemoShowcaseSeeder implements ApplicationRunner {

    /** First new station: when it exists, the history is already there. */
    static final String MARKER_STATION = "Vale Claro University";
    static final String RIDER_EMAIL_FORMAT = "rider%02d@demo.flexmotion.test";
    static final String RIDER_NAME_FORMAT = "Demo Rider %02d";
    static final int BACKGROUND_RIDERS = 12;
    static final int ENDED_TRIPS = 60;
    static final int HISTORY_DAYS = 7;
    static final int EXPIRED_RESERVATIONS = 4;
    static final int COMPLETED_BOOKINGS = 10;
    static final int CLOSED_TICKETS = 6;
    static final int DONE_SWAP_TASKS = 3;

    // Stations: five conventional ones and two accessible hubs.
    private static final List<StationSeed> CONVENTIONAL_STATIONS = List.of(
            new StationSeed(MARKER_STATION, new GeoPoint(40.6303, -8.6576)),
            new StationSeed("Vale Claro Old Town", new GeoPoint(40.6431, -8.6487)),
            new StationSeed("Vale Claro Railway Station", new GeoPoint(40.6436, -8.6397)),
            new StationSeed("Vale Claro Harbour", new GeoPoint(40.6460, -8.6620)),
            new StationSeed("Vale Claro City Park", new GeoPoint(40.6370, -8.6455)));
    private static final List<StationSeed> HUBS = List.of(
            new StationSeed("Vale Claro Hospital Hub", new GeoPoint(40.6352, -8.6559)),
            new StationSeed("Vale Claro Sports Centre Hub", new GeoPoint(40.6480, -8.6430)));
    private static final int CONVENTIONAL_DOCKS = 8;
    private static final int HUB_DOCKS = 24;
    private static final double OVERFLOW_RADIUS_METERS = 10.0;
    private static final LocalTime TECHNICIAN_FROM = LocalTime.of(9, 0);
    private static final LocalTime TECHNICIAN_TO = LocalTime.of(18, 0);

    // Fleet: 12 conventional vehicles and 14 of each accessible type, numbered from 1001.
    private static final String CODE_FORMAT = "%s-%04d";
    private static final int FIRST_CODE_NUMBER = 1001;
    private static final int E_BIKES = 9;
    private static final int CARGO_E_BIKES = 3;
    private static final int ACCESSIBLE_PER_TYPE = 14;
    private static final Map<VehicleType, String> CODE_PREFIXES = Map.of(
            VehicleType.E_BIKE, "EB",
            VehicleType.CARGO_E_BIKE, "CB",
            VehicleType.WHEELCHAIR_BIKE, "WB",
            VehicleType.HANDBIKE, "HB",
            VehicleType.ADAPTED_TRICYCLE, "AT");
    private static final List<VehicleType> ACCESSIBLE_TYPES = List.of(
            VehicleType.WHEELCHAIR_BIKE, VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE);
    private static final int MIN_HEALTHY_BATTERY = 30;
    private static final int BATTERY_STEP = 23;
    private static final int BATTERY_SPAN = 71;

    // Vehicles of the activity in progress; until then they are AVAILABLE like the others.
    private static final List<String> ACTIVE_TRIP_VEHICLES =
            List.of("EB-1001", "EB-1002", "EB-1003", "EB-1004", "CB-1001");
    private static final String UNASSIGNED_TICKET_VEHICLE = "EB-1005";
    private static final String ASSIGNED_TICKET_VEHICLE = "CB-1002";
    private static final Map<String, Integer> LOW_BATTERY_VEHICLES =
            Map.of("EB-1006", 12, "EB-1007", 8, "AT-1001", 15);
    private static final String REMOVED_VEHICLE = "EB-1008";
    private static final String IN_PROGRESS_VEHICLE = "WB-1001";
    private static final String LATE_VEHICLE = "HB-1001";
    private static final Set<String> LIVE_VEHICLES = Stream.of(
                    ACTIVE_TRIP_VEHICLES.stream(),
                    LOW_BATTERY_VEHICLES.keySet().stream(),
                    Stream.of(UNASSIGNED_TICKET_VEHICLE, ASSIGNED_TICKET_VEHICLE, REMOVED_VEHICLE,
                            IN_PROGRESS_VEHICLE, LATE_VEHICLE))
            .flatMap(codes -> codes)
            .collect(Collectors.toUnmodifiableSet());

    // Ended trips: one per vehicle and day, between 08:00 and 19:59, of 6 to 45 minutes.
    private static final LocalTime FIRST_TRIP_TIME = LocalTime.of(8, 0);
    private static final int TRIP_HOURS = 12;
    private static final int TRIP_HOUR_STEP = 5;
    private static final int TRIP_MINUTE_STEP = 13;
    private static final int MINUTES_PER_HOUR = 60;
    private static final int MIN_TRIP_MINUTES = 6;
    private static final int TRIP_MINUTES_STEP = 7;
    private static final int TRIP_MINUTES_SPREAD = 40;
    private static final int DEMO_RIDER_TRIP_EVERY = 6;
    private static final int RESERVED_TRIP_EVERY = 5;
    private static final Duration RESERVATION_LEAD = Duration.ofMinutes(6);
    private static final Duration UNLOCK_DELAY = Duration.ofSeconds(20);
    private static final LocalTime EXPIRED_RESERVATION_TIME = LocalTime.of(21, 0);

    // Active trips started 5, 12, 19, 26 and 33 minutes before the activity is created.
    private static final Duration FIRST_ACTIVE_TRIP_AGE = Duration.ofMinutes(5);
    private static final Duration ACTIVE_TRIP_AGE_STEP = Duration.ofMinutes(7);

    // Accessible bookings: one hour each, within the hubs' technician hours.
    private static final Duration BOOKING_LENGTH = Duration.ofHours(1);
    private static final Duration BOOKED_AHEAD = Duration.ofDays(2);
    private static final Duration SHOWCASE_BOOKED_STEP = Duration.ofHours(1);
    private static final Duration HANDOVER_DELAY = Duration.ofMinutes(2);
    private static final Duration EARLY_RETURN = Duration.ofMinutes(5);
    private static final Duration LATE_RETURN = Duration.ofMinutes(25);
    private static final int LATE_RETURN_BOOKING = 3;
    private static final LocalTime FIRST_COMPLETED_START = LocalTime.of(10, 0);
    private static final int COMPLETED_SLOTS = 4;
    private static final int COMPLETED_SLOT_HOURS = 2;
    private static final Duration IN_PROGRESS_AGE = Duration.ofMinutes(20);
    private static final Duration LATE_AGE = BOOKING_LENGTH.plusMinutes(40);
    private static final List<String> PASSENGERS = List.of("Rui Almeida", "Ana Ferreira",
            "Joana Lopes", "Pedro Santos", "Marta Rocha", "Tiago Pinto", "Sofia Martins",
            "Diogo Carvalho", "Ines Gomes", "Bruno Ribeiro", "Carla Nunes", "Hugo Teixeira");

    // Maintenance.
    private static final Duration ASSIGNED_TICKET_AGE = Duration.ofHours(3);
    private static final String ASSIGNED_TICKET_FAULT = "LOCK_JAMMED";
    private static final String UNASSIGNED_TICKET_NOTE = "Brake lever loose, seen at the dock";
    private static final List<String> CLOSED_TICKET_NOTES = List.of("Flat rear tyre",
            "Chain off the sprocket", "Display not turning on", "Loose mudguard",
            "Seat clamp worn", "Front light flickering");
    private static final LocalTime CLOSED_TICKET_OPENS = LocalTime.of(9, 0);
    private static final int MIN_REPAIR_HOURS = 6;
    private static final int REPAIR_HOURS_STEP = 5;
    private static final int CLOSED_TICKET_VEHICLE_STEP = 7;
    private static final Duration OPEN_SWAP_TASK_AGE_STEP = Duration.ofMinutes(20);
    private static final LocalTime DONE_SWAP_TASK_OPENS = LocalTime.of(14, 0);
    private static final Duration SWAP_DURATION = Duration.ofHours(2);

    // A vehicle applies only readings later than its last one: the history reads a minute early.
    private static final Duration HISTORY_READING_LEAD = Duration.ofMinutes(1);

    private static final String FAKE_PAYMENT_ADAPTER = "fake";

    private static final Logger log = LoggerFactory.getLogger(DemoShowcaseSeeder.class);

    private final VehicleLifecycle lifecycle = new VehicleLifecycle();
    private final DemoProperties demoProperties;
    private final DemoShowcaseProperties showcase;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final PaymentRepository paymentRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final AccessibleBookingRepository bookingRepository;
    private final MaintenanceTicketRepository ticketRepository;
    private final BatterySwapTaskRepository swapTaskRepository;
    private final PricingProperties pricing;
    private final ReservationProperties reservations;
    private final AccessibleBookingProperties bookings;
    private final MaintenanceProperties maintenance;
    private final PaymentProperties payments;
    private final TripCostCalculator costCalculator;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final ObjectProvider<TaskScheduler> schedulers;
    private final boolean fakePayments;

    public DemoShowcaseSeeder(DemoProperties demoProperties, DemoShowcaseProperties showcase,
            StationRepository stationRepository, VehicleRepository vehicleRepository,
            UserRepository userRepository, PaymentMethodRepository paymentMethodRepository,
            PaymentRepository paymentRepository, SupportNeedRepository supportNeedRepository,
            TripRepository tripRepository, ReservationRepository reservationRepository,
            AccessibleBookingRepository bookingRepository,
            MaintenanceTicketRepository ticketRepository,
            BatterySwapTaskRepository swapTaskRepository, PricingProperties pricing,
            ReservationProperties reservations, AccessibleBookingProperties bookings,
            MaintenanceProperties maintenance, PaymentProperties payments,
            TripCostCalculator costCalculator, PasswordEncoder passwordEncoder, Clock clock,
            PlatformTransactionManager transactionManager,
            ObjectProvider<TaskScheduler> schedulers,
            @Value("${flexmotion.payment.adapter}") String paymentAdapter) {
        this.demoProperties = demoProperties;
        this.showcase = showcase;
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.paymentRepository = paymentRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.bookingRepository = bookingRepository;
        this.ticketRepository = ticketRepository;
        this.swapTaskRepository = swapTaskRepository;
        this.pricing = pricing;
        this.reservations = reservations;
        this.bookings = bookings;
        this.maintenance = maintenance;
        this.payments = payments;
        this.costCalculator = costCalculator;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
        this.schedulers = schedulers;
        this.fakePayments = FAKE_PAYMENT_ADAPTER.equals(paymentAdapter);
    }

    /**
     * Creates the history if it is missing, then the activity in progress: scheduled for
     * {@code liveAt} on the presentation day, or now if that time has passed (or no scheduler
     * runs).
     */
    @Override
    public void run(ApplicationArguments args) {
        Instant now = clock.instant();
        Boolean ready = transactions.execute(status -> seedHistoryIfMissing(now));
        if (!Boolean.TRUE.equals(ready)) {
            return;
        }
        Instant liveAt = instantAt(showcase.day(), showcase.liveAt());
        TaskScheduler scheduler = schedulers.getIfUnique();
        if (now.isBefore(liveAt) && scheduler != null) {
            scheduler.schedule(this::seedLiveIfMissing, liveAt);
            log.info("Demo activity in progress scheduled for {}", liveAt);
        } else {
            seedLiveIfMissing();
        }
    }

    /** Returns whether the demo accounts exist, so the activity in progress can follow. */
    private boolean seedHistoryIfMissing(Instant now) {
        Optional<User> operator = userRepository.findByEmail(DemoDataSeeder.OPERATOR_EMAIL);
        if (operator.isEmpty()) {
            log.warn("Demo accounts missing: no showcase data");
            return false;
        }
        if (historySeeded()) {
            log.info("Demo showcase history already present");
        } else {
            seedHistory(operator.get(), now);
        }
        return true;
    }

    private void seedLiveIfMissing() {
        transactions.executeWithoutResult(status -> {
            Optional<User> operator = userRepository.findByEmail(DemoDataSeeder.OPERATOR_EMAIL);
            if (liveSeeded() || operator.isEmpty() || !historySeeded()) {
                log.info("Demo activity in progress already present or history missing");
                return;
            }
            seedLive(operator.get(), clock.instant());
        });
    }

    private boolean historySeeded() {
        return stationRepository.findAllByOrderByNameAsc().stream()
                .anyMatch(station -> station.getName().equals(MARKER_STATION));
    }

    private boolean liveSeeded() {
        return vehicleRepository.findByCode(REMOVED_VEHICLE)
                .map(vehicle -> vehicle.getStatus() == VehicleStatus.REMOVED)
                .orElse(false);
    }

    // ---------------------------------------------------------------- History, at start-up

    private void seedHistory(User operator, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, zone());
        List<Station> stations = saveStations(CONVENTIONAL_STATIONS, false, operator);
        List<Station> hubs = saveStations(HUBS, true, operator);
        List<Vehicle> conventional = saveConventionalVehicles(stations);
        List<Vehicle> accessible = saveAccessibleVehicles(hubs);
        Map<String, PaymentMethod> cards = seedRiders();
        List<SupportNeed> needs = supportNeedRepository.findAllByOrderByNameAsc();

        seedEndedTrips(conventional, stations, cards, today);
        seedExpiredReservations(conventional, cards, today);
        seedCompletedBookings(accessible, needs, cards, today);
        seedClosedTickets(conventional, accessible, operator, today);
        seedDoneSwapTasks(conventional, operator, today);
        seedShowcaseBookings(accessible, needs, cards, now);

        List<Vehicle> fleet = new ArrayList<>(conventional);
        fleet.addAll(accessible);
        Instant readAt = now.minus(HISTORY_READING_LEAD);
        fleet.forEach(vehicle -> report(vehicle, vehicle.getBatteryLevel(),
                vehicle.getStation().getLocation(), readAt));
        log.info("Seeded the demo showcase history: {} stations, {} vehicles, {} riders",
                stations.size() + hubs.size(), fleet.size(), BACKGROUND_RIDERS);
    }

    /** Hubs are staffed by the demo operator, like the first hub (US-17). */
    private List<Station> saveStations(List<StationSeed> seeds, boolean accessible,
            User operator) {
        List<Station> stations = seeds.stream()
                .map(seed -> accessible
                        ? Station.accessible(seed.name(), seed.location(), HUB_DOCKS, true,
                                TECHNICIAN_FROM, TECHNICIAN_TO)
                        : Station.conventional(seed.name(), seed.location(),
                                CONVENTIONAL_DOCKS, OVERFLOW_RADIUS_METERS))
                .toList();
        if (accessible) {
            stations.forEach(hub -> hub.addTechnician(operator));
        }
        return stationRepository.saveAll(stations);
    }

    /** Vehicle n is docked at station n modulo the number of stations. */
    private List<Vehicle> saveConventionalVehicles(List<Station> stations) {
        List<Vehicle> vehicles = new ArrayList<>();
        addVehicles(vehicles, VehicleType.E_BIKE, E_BIKES, stations);
        addVehicles(vehicles, VehicleType.CARGO_E_BIKE, CARGO_E_BIKES, stations);
        return vehicleRepository.saveAll(vehicles);
    }

    /** Interleaved by type (WB, HB, AT, WB, ...), so any run of them mixes the three types. */
    private List<Vehicle> saveAccessibleVehicles(List<Station> hubs) {
        List<Vehicle> vehicles = new ArrayList<>();
        for (int n = 0; n < ACCESSIBLE_PER_TYPE; n++) {
            for (VehicleType type : ACCESSIBLE_TYPES) {
                vehicles.add(newVehicle(type, n, hubs.get(vehicles.size() % hubs.size())));
            }
        }
        return vehicleRepository.saveAll(vehicles);
    }

    private static void addVehicles(List<Vehicle> vehicles, VehicleType type, int count,
            List<Station> stations) {
        for (int n = 0; n < count; n++) {
            vehicles.add(newVehicle(type, n, stations.get(vehicles.size() % stations.size())));
        }
    }

    private static Vehicle newVehicle(VehicleType type, int n, Station station) {
        String code = String.format(CODE_FORMAT, CODE_PREFIXES.get(type), FIRST_CODE_NUMBER + n);
        int battery = MIN_HEALTHY_BATTERY + (n * BATTERY_STEP + type.ordinal()) % BATTERY_SPAN;
        return new Vehicle(code, type, battery, station);
    }

    /**
     * Riders behind the activity, with the demo password; the presentation logs in only with the
     * demo accounts. Returns the default card of every rider, the demo rider's included, when
     * payments use the fake gateway (no card, no payment records).
     */
    private Map<String, PaymentMethod> seedRiders() {
        String passwordHash = passwordEncoder.encode(demoProperties.password());
        List<User> riders = new ArrayList<>();
        for (int n = 1; n <= BACKGROUND_RIDERS; n++) {
            User rider = new User(String.format(RIDER_NAME_FORMAT, n), riderEmail(n),
                    passwordHash, DemoDataSeeder.BIRTH_DATE);
            rider.changeRole(Role.END_USER);
            rider.confirmEmail();
            riders.add(rider);
        }
        userRepository.saveAll(riders);
        if (fakePayments) {
            for (User rider : riders) {
                PaymentMethod card = new PaymentMethod(rider.getEmail(),
                        FakePaymentAdapter.APPROVED_CARD, DemoDataSeeder.CARD_LAST4);
                card.makeDefault();
                paymentMethodRepository.save(card);
            }
        }
        return cards();
    }

    /**
     * About 60 trips over the last 7 days, one per vehicle and day, each with its released
     * deposit and its captured payment. Every 6th trip is the demo rider's and every 5th one
     * fulfils a reservation (BR6).
     */
    private void seedEndedTrips(List<Vehicle> vehicles, List<Station> stations,
            Map<String, PaymentMethod> cards, LocalDate today) {
        for (int i = 0; i < ENDED_TRIPS; i++) {
            Vehicle vehicle = vehicles.get(i % vehicles.size());
            String username = i % DEMO_RIDER_TRIP_EVERY == 0
                    ? DemoDataSeeder.RIDER_EMAIL
                    : riderEmail(i % BACKGROUND_RIDERS + 1);
            LocalTime time = FIRST_TRIP_TIME
                    .plusHours((long) i * TRIP_HOUR_STEP % TRIP_HOURS)
                    .plusMinutes((long) i * TRIP_MINUTE_STEP % MINUTES_PER_HOUR);
            Instant requestedAt = instantAt(today.minusDays(1L + i % HISTORY_DAYS), time);

            Reservation reservation = null;
            if (i % RESERVED_TRIP_EVERY == 0) {
                reservation = new Reservation(username, vehicle,
                        requestedAt.minus(RESERVATION_LEAD), reservations.hold(),
                        reservations.fee());
                reservation.fulfil(requestedAt);
                reservationRepository.save(reservation);
            }
            Trip trip = new Trip(username, vehicle, requestedAt, reservation);
            Instant startedAt = requestedAt.plus(UNLOCK_DELAY);
            trip.start(startedAt, pricing.maxTripMinutes());
            Duration length = Duration.ofMinutes(
                    MIN_TRIP_MINUTES + (long) i * TRIP_MINUTES_STEP % TRIP_MINUTES_SPREAD);
            trip.end(startedAt.plus(length), stations.get((i + 1) % stations.size()),
                    costCalculator.calculate(length, trip.reservationFeeDue(),
                            trip.getMaxTripMinutes()));
            tripRepository.save(trip);
            chargeEndedTrip(trip, cards.get(username));
        }
    }

    private void chargeEndedTrip(Trip trip, PaymentMethod card) {
        if (card == null) {
            return;
        }
        Payment deposit = new Payment(PaymentType.DEPOSIT, payments.depositAmount(), card, trip,
                trip.getRequestedAt());
        deposit.markAuthorized(gatewayRef("deposit", trip.getId()));
        deposit.markReleased();
        Payment charge = new Payment(PaymentType.TRIP, trip.getCost().total(), card, trip,
                trip.getEndedAt());
        charge.markCaptured(gatewayRef("trip", trip.getId()));
        paymentRepository.saveAll(List.of(deposit, charge));
    }

    /** Reservations never unlocked: expired, with their fee charged (BR5, BR6). */
    private void seedExpiredReservations(List<Vehicle> vehicles, Map<String, PaymentMethod> cards,
            LocalDate today) {
        BigDecimal fee = reservations.fee();
        for (int i = 0; i < EXPIRED_RESERVATIONS; i++) {
            String username = i == 0 ? DemoDataSeeder.RIDER_EMAIL : riderEmail(i);
            Reservation reservation = new Reservation(username, vehicles.get(i),
                    instantAt(today.minusDays(1L + i), EXPIRED_RESERVATION_TIME),
                    reservations.hold(), fee);
            reservation.expire(reservation.getExpiresAt());
            reservationRepository.save(reservation);
            PaymentMethod card = cards.get(username);
            if (card != null && fee.signum() > 0) {
                Payment charge = new Payment(PaymentType.RESERVATION_FEE, fee, card, reservation,
                        reservation.getExpiresAt());
                charge.markCaptured(gatewayRef("fee", reservation.getId()));
                paymentRepository.save(charge);
            }
        }
    }

    /** Bookings of the last 7 days, handed over and returned; one came back late. */
    private void seedCompletedBookings(List<Vehicle> vehicles, List<SupportNeed> needs,
            Map<String, PaymentMethod> cards, LocalDate today) {
        for (int i = 0; i < COMPLETED_BOOKINGS; i++) {
            Vehicle vehicle = vehicles.get(i % vehicles.size());
            LocalTime start = FIRST_COMPLETED_START
                    .plusHours((long) i % COMPLETED_SLOTS * COMPLETED_SLOT_HOURS);
            Instant startsAt = instantAt(today.minusDays(1L + i % HISTORY_DAYS), start);
            String username = i == 0 ? DemoDataSeeder.RIDER_EMAIL : riderEmail(i);
            boolean late = i == LATE_RETURN_BOOKING;
            book(username, vehicle, startsAt, startsAt.minus(BOOKED_AHEAD), i, needs, cards)
                    .ifPresent(booking -> {
                        booking.start(startsAt.plus(HANDOVER_DELAY));
                        booking.complete(late
                                ? booking.getEndsAt().plus(LATE_RETURN)
                                : booking.getEndsAt().minus(EARLY_RETURN), ReturnCondition.OK);
                    });
        }
    }

    /** Repairs of the last week, for the mean time to repair; all within the SLA. */
    private void seedClosedTickets(List<Vehicle> conventional, List<Vehicle> accessible,
            User operator, LocalDate today) {
        List<Vehicle> vehicles = new ArrayList<>(conventional);
        vehicles.addAll(accessible);
        for (int i = 0; i < CLOSED_TICKETS; i++) {
            Instant openedAt = instantAt(today.minusDays(1L + i), CLOSED_TICKET_OPENS);
            MaintenanceTicket ticket = MaintenanceTicket.forStaff(
                    vehicles.get(i * CLOSED_TICKET_VEHICLE_STEP % vehicles.size()),
                    CLOSED_TICKET_NOTES.get(i % CLOSED_TICKET_NOTES.size()), openedAt,
                    maintenance.ticketSla());
            ticket.assignTo(operator);
            ticket.close(openedAt.plus(Duration.ofHours(
                    MIN_REPAIR_HOURS + (long) i * REPAIR_HOURS_STEP)));
            ticketRepository.save(ticket);
        }
    }

    private void seedDoneSwapTasks(List<Vehicle> vehicles, User operator, LocalDate today) {
        for (int i = 0; i < DONE_SWAP_TASKS; i++) {
            Instant createdAt = instantAt(today.minusDays(2L + i), DONE_SWAP_TASK_OPENS);
            BatterySwapTask task = new BatterySwapTask(
                    vehicles.get(vehicles.size() - 1 - i), createdAt);
            task.complete(operator, createdAt.plus(SWAP_DURATION));
            swapTaskRepository.save(task);
        }
    }

    /**
     * Confirmed bookings on the presentation day, with start times spread evenly from the first
     * to the last start (for example 11:00, 11:09, ..., 12:40), on vehicles the activity in
     * progress leaves free. The first one is the demo rider's.
     */
    private void seedShowcaseBookings(List<Vehicle> accessible, List<SupportNeed> needs,
            Map<String, PaymentMethod> cards, Instant now) {
        List<Vehicle> free = accessible.stream()
                .filter(vehicle -> !LIVE_VEHICLES.contains(vehicle.getCode()))
                .toList();
        int count = Math.min(showcase.bookings(), free.size());
        long spanMinutes = Duration.between(showcase.firstBookingStart(),
                showcase.lastBookingStart()).toMinutes();
        for (int i = 0; i < count; i++) {
            LocalTime start = showcase.firstBookingStart()
                    .plusMinutes(count == 1 ? 0 : spanMinutes * i / (count - 1));
            Instant startsAt = instantAt(showcase.day(), start);
            Instant bookedAt = now.minus(SHOWCASE_BOOKED_STEP.multipliedBy(i + 1L));
            if (!bookedAt.isBefore(startsAt)) {
                bookedAt = startsAt.minus(BOOKED_AHEAD);
            }
            String username = i == 0 ? DemoDataSeeder.RIDER_EMAIL : riderEmail(i);
            book(username, free.get(i), startsAt, bookedAt, i, needs, cards);
        }
    }

    // ---------------------------------------------------- Activity in progress, at liveAt

    private void seedLive(User operator, Instant now) {
        Map<String, PaymentMethod> cards = cards();
        List<SupportNeed> needs = supportNeedRepository.findAllByOrderByNameAsc();
        Map<String, GeoPoint> takenFrom = new HashMap<>();

        seedActiveTrips(cards, now, takenFrom);
        seedOngoingBookings(needs, cards, now, takenFrom);
        seedOpenTickets(operator, now);
        seedOpenSwapTasks(now);
        available(REMOVED_VEHICLE).ifPresent(vehicle -> {
            takenFrom.put(vehicle.getCode(), vehicle.getStation().getLocation());
            lifecycle.apply(vehicle, VehicleState.REMOVED);
            vehicle.undock();
        });

        for (String code : LIVE_VEHICLES) {
            vehicleRepository.findByCode(code).ifPresent(vehicle -> {
                Station station = vehicle.getStation();
                GeoPoint position = station != null
                        ? station.getLocation()
                        : takenFrom.get(code);
                if (position != null) {
                    report(vehicle, LOW_BATTERY_VEHICLES.getOrDefault(code,
                            vehicle.getBatteryLevel()), position, now);
                }
            });
        }
        log.info("Seeded the demo activity in progress");
    }

    /** Trips in progress, each by another rider, with the deposit held (BR16). */
    private void seedActiveTrips(Map<String, PaymentMethod> cards, Instant now,
            Map<String, GeoPoint> takenFrom) {
        for (int i = 0; i < ACTIVE_TRIP_VEHICLES.size(); i++) {
            String username = riderEmail(i + 1);
            Instant requestedAt = now.minus(
                    FIRST_ACTIVE_TRIP_AGE.plus(ACTIVE_TRIP_AGE_STEP.multipliedBy(i)));
            available(ACTIVE_TRIP_VEHICLES.get(i)).ifPresent(vehicle -> {
                takenFrom.put(vehicle.getCode(), vehicle.getStation().getLocation());
                Trip trip = new Trip(username, vehicle, requestedAt);
                trip.start(requestedAt.plus(UNLOCK_DELAY), pricing.maxTripMinutes());
                vehicle.startUse();
                tripRepository.save(trip);
                PaymentMethod card = cards.get(username);
                if (card != null) {
                    Payment deposit = new Payment(PaymentType.DEPOSIT, payments.depositAmount(),
                            card, trip, requestedAt);
                    deposit.markAuthorized(gatewayRef("deposit", trip.getId()));
                    paymentRepository.save(deposit);
                }
            });
        }
    }

    /** One booking in progress and one past its end, both away from the hub (US-18). */
    private void seedOngoingBookings(List<SupportNeed> needs, Map<String, PaymentMethod> cards,
            Instant now, Map<String, GeoPoint> takenFrom) {
        startBooking(IN_PROGRESS_VEHICLE, now.minus(IN_PROGRESS_AGE), BACKGROUND_RIDERS - 1,
                needs, cards, takenFrom);
        startBooking(LATE_VEHICLE, now.minus(LATE_AGE), BACKGROUND_RIDERS, needs, cards,
                takenFrom);
    }

    private void startBooking(String code, Instant startsAt, int rider, List<SupportNeed> needs,
            Map<String, PaymentMethod> cards, Map<String, GeoPoint> takenFrom) {
        available(code).ifPresent(vehicle -> {
            takenFrom.put(code, vehicle.getStation().getLocation());
            book(riderEmail(rider), vehicle, startsAt, startsAt.minus(BOOKED_AHEAD), rider,
                    needs, cards).ifPresent(booking -> {
                        booking.start(startsAt.plus(HANDOVER_DELAY));
                        vehicle.startUse();
                    });
        });
    }

    /**
     * BR24: one ticket without a technician, half the alert lead before its deadline, so the
     * dashboard shows the SLA alert, and one fault already assigned.
     */
    private void seedOpenTickets(User operator, Instant now) {
        Duration sla = maintenance.ticketSla();
        available(UNASSIGNED_TICKET_VEHICLE).ifPresent(vehicle -> {
            ticketRepository.save(MaintenanceTicket.forStaff(vehicle, UNASSIGNED_TICKET_NOTE,
                    now.minus(sla).plus(maintenance.slaAlertLead().dividedBy(2)), sla));
            lifecycle.apply(vehicle, VehicleState.MAINTENANCE);
        });
        available(ASSIGNED_TICKET_VEHICLE).ifPresent(vehicle -> {
            MaintenanceTicket fault = MaintenanceTicket.forFaultEvent(vehicle,
                    ASSIGNED_TICKET_FAULT, now.minus(ASSIGNED_TICKET_AGE), sla);
            fault.assignTo(operator);
            ticketRepository.save(fault);
            lifecycle.apply(vehicle, VehicleState.MAINTENANCE);
        });
    }

    /** BR4: below 20 % a vehicle has an open battery-swap task and waits in MAINTENANCE. */
    private void seedOpenSwapTasks(Instant now) {
        List<String> codes = LOW_BATTERY_VEHICLES.keySet().stream().sorted().toList();
        for (int i = 0; i < codes.size(); i++) {
            Instant createdAt = now.minus(OPEN_SWAP_TASK_AGE_STEP.multipliedBy(i + 1L));
            available(codes.get(i)).ifPresent(vehicle -> {
                swapTaskRepository.save(new BatterySwapTask(vehicle, createdAt));
                lifecycle.apply(vehicle, VehicleState.MAINTENANCE);
            });
        }
    }

    /** The vehicle, if it is still AVAILABLE; someone may have used it since the history. */
    private Optional<Vehicle> available(String code) {
        Optional<Vehicle> vehicle = vehicleRepository.findByCode(code)
                .filter(candidate -> candidate.getStatus() == VehicleStatus.AVAILABLE
                        && candidate.getStation() != null);
        if (vehicle.isEmpty()) {
            log.warn("Demo vehicle {} is not available: left out of the activity", code);
        }
        return vehicle;
    }

    // ------------------------------------------------------------------------- Shared

    /**
     * A confirmed, paid booking at the vehicle's hub, for a passenger with a support need that
     * gives access to the vehicle's type (BR19). None when the catalogue has no such need.
     */
    private Optional<AccessibleBooking> book(String username, Vehicle vehicle, Instant startsAt,
            Instant bookedAt, int passenger, List<SupportNeed> needs,
            Map<String, PaymentMethod> cards) {
        Optional<SupportNeed> need = needs.stream()
                .filter(candidate -> candidate.isEligibleFor(vehicle.getType()))
                .findFirst();
        if (need.isEmpty()) {
            return Optional.empty();
        }
        Station hub = vehicle.getStation();
        AccessibleBooking booking = bookingRepository.save(new AccessibleBooking(username,
                vehicle, hub, hub, startsAt, startsAt.plus(BOOKING_LENGTH), bookings.price(),
                bookedAt, new Passenger(PASSENGERS.get(passenger % PASSENGERS.size()),
                        vehicle.getType() == VehicleType.WHEELCHAIR_BIKE, Set.of(need.get()),
                        null)));
        PaymentMethod card = cards.get(username);
        if (card != null) {
            Payment charge = new Payment(PaymentType.ACCESSIBLE_BOOKING, bookings.price(), card,
                    booking, bookedAt);
            charge.markCaptured(gatewayRef("booking", booking.getId()));
            paymentRepository.save(charge);
        }
        return Optional.of(booking);
    }

    /** Default cards of the demo rider and the background riders (none without fake payments). */
    private Map<String, PaymentMethod> cards() {
        Map<String, PaymentMethod> cards = new LinkedHashMap<>();
        List<String> riders = new ArrayList<>();
        riders.add(DemoDataSeeder.RIDER_EMAIL);
        for (int n = 1; n <= BACKGROUND_RIDERS; n++) {
            riders.add(riderEmail(n));
        }
        riders.forEach(rider -> paymentMethodRepository.findByUsernameAndDefaultMethodTrue(rider)
                .ifPresent(card -> cards.put(rider, card)));
        return cards;
    }

    /** A telemetry reading, so the fleet table shows the battery; open only while in use. */
    private static void report(Vehicle vehicle, int battery, GeoPoint position, Instant at) {
        vehicle.applyTelemetry(new TelemetryReading(vehicle.getCode(), at, battery, position,
                vehicle.getStatus() != VehicleStatus.IN_USE, null));
    }

    private Instant instantAt(LocalDate day, LocalTime time) {
        return day.atTime(time).atZone(zone()).toInstant();
    }

    private ZoneId zone() {
        return bookings.timeZone();
    }

    static String riderEmail(int n) {
        return String.format(RIDER_EMAIL_FORMAT, n);
    }

    private static String gatewayRef(String kind, Long id) {
        return "demo_" + kind + "_" + id;
    }

    private record StationSeed(String name, GeoPoint location) {
    }
}