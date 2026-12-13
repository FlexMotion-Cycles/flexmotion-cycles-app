package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.IndicatorsProperties;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidIndicatorsPeriodException;

@Service
public class ContractIndicatorsService {

    private static final int SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final Set<BookingStatus> NOT_USES =
            EnumSet.of(BookingStatus.CANCELLED, BookingStatus.NO_SHOW);

    private final VehicleRepository vehicleRepository;
    private final TripRepository tripRepository;
    private final AccessibleBookingRepository accessibleBookingRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final IndicatorsProperties indicatorsProperties;
    private final MaintenanceProperties maintenanceProperties;
    private final Clock clock;

    public ContractIndicatorsService(VehicleRepository vehicleRepository,
            TripRepository tripRepository,
            AccessibleBookingRepository accessibleBookingRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            BatterySwapTaskRepository batterySwapTaskRepository,
            IndicatorsProperties indicatorsProperties,
            MaintenanceProperties maintenanceProperties, Clock clock) {
        this.vehicleRepository = vehicleRepository;
        this.tripRepository = tripRepository;
        this.accessibleBookingRepository = accessibleBookingRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.indicatorsProperties = indicatorsProperties;
        this.maintenanceProperties = maintenanceProperties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusinessIndicators businessIndicators(LocalDate from, LocalDate to) {
        Instant now = clock.instant();
        ZoneId zone = indicatorsProperties.timeZone();
        if (from.isAfter(to) || to.isAfter(LocalDate.ofInstant(now, zone))) {
            throw new InvalidIndicatorsPeriodException(from, to);
        }
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant periodEnd = to.plusDays(1).atStartOfDay(zone).toInstant();
        Instant end = periodEnd.isBefore(now) ? periodEnd : now;

        List<TimeInterval> serviceHours = serviceHours(from, to, new TimeInterval(start, end));
        BigDecimal fleetServiceSeconds = BigDecimal
                .valueOf(vehicleRepository.countByStatusNot(VehicleStatus.REMOVED))
                .multiply(BigDecimal.valueOf(seconds(serviceHours)));
        BigDecimal upSeconds = fleetServiceSeconds.subtract(BigDecimal.valueOf(
                secondsWithin(downtimeByVehicle(start, end, now), serviceHours)));
        BigDecimal inUseSeconds = BigDecimal.valueOf(
                secondsWithin(useByVehicle(start, end, now), serviceHours));
        boolean measurable = fleetServiceSeconds.signum() > 0;
        BigDecimal target = indicatorsProperties.availabilityTarget();
        Duration meanTimeToRepair = meanTimeToRepair(start, end);
        Duration repairSla = maintenanceProperties.ticketSla();

        return new BusinessIndicators(
                measurable ? percent(inUseSeconds, fleetServiceSeconds) : null,
                measurable ? percent(upSeconds, fleetServiceSeconds) : null,
                target.multiply(HUNDRED).setScale(SCALE, RoundingMode.HALF_UP),
                measurable ? upSeconds.compareTo(fleetServiceSeconds.multiply(target)) >= 0 : null,
                usesPerDay(from, to, start, end),
                meanTimeToRepair, repairSla,
                meanTimeToRepair == null ? null : meanTimeToRepair.compareTo(repairSla) <= 0);
    }

    private List<TimeInterval> serviceHours(LocalDate from, LocalDate to, TimeInterval period) {
        ZoneId zone = indicatorsProperties.timeZone();
        LocalTime opens = indicatorsProperties.serviceHoursFrom();
        LocalTime closes = indicatorsProperties.serviceHoursTo();
        return from.datesUntil(to.plusDays(1))
                .map(day -> new TimeInterval(day.atTime(opens).atZone(zone).toInstant(),
                        day.atTime(closes).atZone(zone).toInstant()).clippedTo(period))
                .toList();
    }

    private Collection<List<TimeInterval>> downtimeByVehicle(Instant start, Instant end,
            Instant now) {
        Map<Long, List<TimeInterval>> byVehicle = new HashMap<>();
        maintenanceTicketRepository.findOverlapping(start, end).forEach(ticket -> add(byVehicle,
                ticket.getVehicle(), ticket.getOpenedAt(), ticket.getClosedAt(), now));
        batterySwapTaskRepository.findOverlapping(start, end).forEach(task -> add(byVehicle,
                task.getVehicle(), task.getCreatedAt(), task.getCompletedAt(), now));
        return byVehicle.values();
    }

    private Collection<List<TimeInterval>> useByVehicle(Instant start, Instant end, Instant now) {
        Map<Long, List<TimeInterval>> byVehicle = new HashMap<>();
        tripRepository.findStartedOverlapping(start, end).forEach(trip -> add(byVehicle,
                trip.getVehicle(), trip.getStartedAt(), trip.getEndedAt(), now));
        accessibleBookingRepository.findOverlapping(NOT_USES, start, end).forEach(booking -> add(
                byVehicle, booking.getVehicle(), booking.getStartsAt(), booking.getEndsAt(), now));
        return byVehicle.values();
    }

    private static void add(Map<Long, List<TimeInterval>> byVehicle, Vehicle vehicle,
            Instant from, Instant until, Instant now) {
        Instant end = until == null || until.isAfter(now) ? now : until;
        byVehicle.computeIfAbsent(vehicle.getId(), id -> new ArrayList<>())
                .add(new TimeInterval(from, end));
    }

    private static long secondsWithin(Collection<List<TimeInterval>> byVehicle,
            List<TimeInterval> serviceHours) {
        return seconds(byVehicle.stream()
                .flatMap(intervals -> TimeInterval.merge(intervals).stream())
                .flatMap(interval -> serviceHours.stream().map(interval::clippedTo))
                .toList());
    }

    private static long seconds(List<TimeInterval> intervals) {
        return intervals.stream().map(TimeInterval::length).mapToLong(Duration::toSeconds).sum();
    }

    private BigDecimal usesPerDay(LocalDate from, LocalDate to, Instant start, Instant end) {
        long uses = tripRepository.countByStartedAtGreaterThanEqualAndStartedAtLessThan(start, end)
                + accessibleBookingRepository
                        .countByStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNotIn(
                                start, end, NOT_USES);
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return BigDecimal.valueOf(uses)
                .divide(BigDecimal.valueOf(days), SCALE, RoundingMode.HALF_UP);
    }

    private Duration meanTimeToRepair(Instant start, Instant end) {
        List<MaintenanceTicket> repaired = maintenanceTicketRepository
                .findByClosedAtGreaterThanEqualAndClosedAtLessThan(start, end);
        if (repaired.isEmpty()) {
            return null;
        }
        return repaired.stream()
                .map(ticket -> Duration.between(ticket.getOpenedAt(), ticket.getClosedAt()))
                .reduce(Duration.ZERO, Duration::plus)
                .dividedBy(repaired.size());
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return part.multiply(HUNDRED).divide(whole, SCALE, RoundingMode.HALF_UP);
    }
}
