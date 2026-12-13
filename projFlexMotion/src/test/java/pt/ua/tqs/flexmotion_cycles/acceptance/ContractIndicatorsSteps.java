package pt.ua.tqs.flexmotion_cycles.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.config.IndicatorsProperties;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalMetricsRecorder;

public class ContractIndicatorsSteps {

    private static final String INDICATORS_URL = "/api/client/indicators";
    private static final GeoPoint CENTRE = new GeoPoint(40.6405, -8.6538);
    private static final int DOCKS = 20;
    private static final double OVERFLOW_RADIUS_METERS = 10.0;
    private static final int BATTERY = 80;
    private static final LocalTime SERVICE_OPENS = LocalTime.of(7, 0);
    private static final LocalTime SERVICE_CLOSES = LocalTime.of(22, 0);
    private static final LocalTime USES_START = LocalTime.of(9, 0);
    private static final LocalTime TICKET_OPENED = LocalTime.of(8, 0);
    private static final LocalTime READINGS_START = LocalTime.of(10, 0);
    private static final LocalTime ASKED_AT = LocalTime.NOON;
    private static final Duration TRIP_DURATION = Duration.ofMinutes(20);
    private static final Duration BOOKING_DURATION = Duration.ofHours(2);
    private static final Duration READING_INTERVAL = Duration.ofMinutes(5);
    private static final int MAX_TRIP_MINUTES = 90;
    private static final String RIDER = "ines";
    private static final String MET = "met";
    private static final BigDecimal BOOKING_PRICE = new BigDecimal("5.00");
    private static final TripCost NO_COST = new TripCost(BigDecimal.ZERO, 0, 0,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    private final MockMvc mockMvc;
    private final StationRepository stationRepository;
    private final VehicleRepository vehicleRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TripRepository tripRepository;
    private final AccessibleBookingRepository accessibleBookingRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final JdbcTemplate jdbcTemplate;
    private final FakeTelemetryAdapter telemetry;
    private final TechnicalMetricsRecorder metricsRecorder;
    private final IndicatorsProperties indicatorsProperties;
    private final MaintenanceProperties maintenanceProperties;
    private final MutableClock clock;

    private final List<Vehicle> fleet = new ArrayList<>();
    private Station station;
    private ResultActions response;

    public ContractIndicatorsSteps(MockMvc mockMvc, StationRepository stationRepository,
            VehicleRepository vehicleRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            TripRepository tripRepository,
            AccessibleBookingRepository accessibleBookingRepository,
            SupportNeedRepository supportNeedRepository, JdbcTemplate jdbcTemplate,
            FakeTelemetryAdapter telemetry, TechnicalMetricsRecorder metricsRecorder,
            IndicatorsProperties indicatorsProperties,
            MaintenanceProperties maintenanceProperties, MutableClock clock) {
        this.mockMvc = mockMvc;
        this.stationRepository = stationRepository;
        this.vehicleRepository = vehicleRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.accessibleBookingRepository = accessibleBookingRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.telemetry = telemetry;
        this.metricsRecorder = metricsRecorder;
        this.indicatorsProperties = indicatorsProperties;
        this.maintenanceProperties = maintenanceProperties;
        this.clock = clock;
    }

    @ParameterType("\\d{4}-\\d{2}-\\d{2}")
    public LocalDate date(String value) {
        return LocalDate.parse(value);
    }

    @ParameterType("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}")
    public LocalDateTime dateTime(String value) {
        return LocalDateTime.parse(value.replace(' ', 'T'));
    }

    @Given("a fleet of {int} vehicles")
    public void aFleetOf(int vehicles) {
        station = stationRepository.save(Station.conventional("Indicators Central", CENTRE,
                DOCKS, OVERFLOW_RADIUS_METERS));
        IntStream.rangeClosed(1, vehicles).forEach(n -> fleet.add(vehicleRepository.save(
                new Vehicle("EB-%02d".formatted(n), VehicleType.E_BIKE, BATTERY, station))));
    }

    @Given("service hours from 07:00 to 22:00")
    public void serviceHoursFromSevenToTwentyTwo() {
        assertThat(indicatorsProperties.serviceHoursFrom()).isEqualTo(SERVICE_OPENS);
        assertThat(indicatorsProperties.serviceHoursTo()).isEqualTo(SERVICE_CLOSES);
    }

    @Given("vehicles out of service for {int} service hours in total on {date}")
    public void vehiclesOutOfServiceFor(int hours, LocalDate day) {
        spreadOverTheFleet(hours, day).forEach(
                time -> saveClosedTicket(time.vehicle(), time.start(), time.end()));
    }

    @Given("a vehicle out of service from {dateTime} to {dateTime}")
    public void aVehicleOutOfServiceFrom(LocalDateTime from, LocalDateTime to) {
        saveClosedTicket(fleet.get(0), at(from), at(to));
    }

    @Given("a maintenance ticket closed {int} h {int} min after it opened on {date}")
    public void aMaintenanceTicketClosedAfter(int hours, int minutes, LocalDate day) {
        Instant openedAt = at(day.atTime(TICKET_OPENED));
        saveClosedTicket(fleet.get(0), openedAt,
                openedAt.plus(Duration.ofHours(hours).plusMinutes(minutes)));
    }

    @Given("{int} trips started between {date} and {date}")
    public void tripsStartedBetween(int trips, LocalDate from, LocalDate to) {
        List<LocalDate> days = from.datesUntil(to.plusDays(1)).toList();
        for (int i = 0; i < trips; i++) {
            Instant start = at(days.get(i % days.size()).atTime(USES_START));
            saveEndedTrip(fleet.get(i), start, start.plus(TRIP_DURATION));
        }
    }

    @Given("{int} accessible bookings starting between {date} and {date}, {int} of them cancelled")
    public void accessibleBookingsStartingBetween(int bookings, LocalDate from, LocalDate to,
            int cancelled) {
        Station hub = stationRepository.save(Station.accessible("Indicators Hub", CENTRE, DOCKS,
                true, SERVICE_OPENS, SERVICE_CLOSES));
        SupportNeed need = TestPassengers.savedNeedFor(supportNeedRepository,
                VehicleType.HANDBIKE);
        List<LocalDate> days = from.datesUntil(to.plusDays(1)).toList();
        for (int i = 0; i < bookings; i++) {
            Vehicle handbike = vehicleRepository.save(new Vehicle("HB-%02d".formatted(i + 1),
                    VehicleType.HANDBIKE, BATTERY, hub));
            Instant start = at(days.get(i % days.size()).atTime(USES_START));
            AccessibleBooking booking = accessibleBookingRepository.save(new AccessibleBooking(
                    RIDER, handbike, hub, hub, start, start.plus(BOOKING_DURATION),
                    BOOKING_PRICE, start.minus(Duration.ofDays(1)),
                    TestPassengers.passengerWith(need)));
            if (i < cancelled) {
                jdbcTemplate.update("UPDATE accessible_bookings SET status = ? WHERE id = ?",
                        BookingStatus.CANCELLED.name(), booking.getId());
            }
        }
    }

    @Given("trips lasting {int} hours in total during service hours on {date}")
    public void tripsLastingDuringServiceHours(int hours, LocalDate day) {
        spreadOverTheFleet(hours, day).forEach(
                time -> saveEndedTrip(time.vehicle(), time.start(), time.end()));
    }

    @Given("telemetry readings processed {int} second and {int} seconds after their timestamp on {date}")
    public void telemetryReadingsProcessedAfter(int firstLag, int secondLag, LocalDate day) {
        Instant firstReading = at(day.atTime(READINGS_START));
        reportReadingProcessedAfter(fleet.get(0), firstReading, firstLag);
        reportReadingProcessedAfter(fleet.get(1), firstReading.plus(READING_INTERVAL), secondLag);
        metricsRecorder.saveSample();
    }

    @When("the client manager asks for the indicators from {date} to {date}")
    public void theClientManagerAsksForTheIndicators(LocalDate from, LocalDate to)
            throws Exception {
        response = askForTheIndicators(user("paulo").roles("CLIENT_MANAGER"), from, to);
    }

    @When("an operator asks for the indicators from {date} to {date}")
    public void anOperatorAsksForTheIndicators(LocalDate from, LocalDate to) throws Exception {
        response = askForTheIndicators(user("sofia").roles("OPERATOR"), from, to);
    }

    @Then("the availability is {bigdecimal} %")
    public void theAvailabilityIs(BigDecimal availability) throws Exception {
        expectIndicator("$.business.availabilityPercent", availability.doubleValue());
    }

    @Then("the availability SLA is {word}")
    public void theAvailabilitySlaIs(String result) throws Exception {
        expectIndicator("$.business.availabilityTargetMet", MET.equals(result));
    }

    @Then("the mean time to repair SLA is {word}")
    public void theMeanTimeToRepairSlaIs(String result) throws Exception {
        expectIndicator("$.business.repairSlaMet", MET.equals(result));
    }

    @Then("the uses per day are {bigdecimal}")
    public void theUsesPerDayAre(BigDecimal usesPerDay) throws Exception {
        expectIndicator("$.business.usesPerDay", usesPerDay.doubleValue());
    }

    @Then("the utilisation is {bigdecimal} %")
    public void theUtilisationIs(BigDecimal utilisation) throws Exception {
        expectIndicator("$.business.utilisationPercent", utilisation.doubleValue());
    }

    @Then("the mean telemetry lag is {double} seconds and the maximum is {double} seconds")
    public void theTelemetryLagIs(double mean, double maximum) throws Exception {
        expectIndicator("$.technical.meanTelemetryLagSeconds", mean);
        expectIndicator("$.technical.maxTelemetryLagSeconds", maximum);
    }

    @Then("the request is forbidden")
    public void theRequestIsForbidden() throws Exception {
        response.andExpect(status().isForbidden());
    }

    private ResultActions askForTheIndicators(RequestPostProcessor caller, LocalDate from,
            LocalDate to) throws Exception {
        clock.setInstant(at(to.plusDays(1).atTime(ASKED_AT)));
        return mockMvc.perform(get(INDICATORS_URL).param("from", from.toString())
                .param("to", to.toString()).with(caller));
    }

    private void expectIndicator(String path, Object expected) throws Exception {
        response.andExpect(status().isOk()).andExpect(jsonPath(path).value(expected));
    }

    private List<VehicleTime> spreadOverTheFleet(int hours, LocalDate day) {
        int perVehicle = (int) Duration.between(SERVICE_OPENS, SERVICE_CLOSES).toHours();
        Instant opens = at(day.atTime(SERVICE_OPENS));
        List<VehicleTime> times = new ArrayList<>();
        for (int i = 0, left = hours; left > 0; i++, left -= perVehicle) {
            times.add(new VehicleTime(fleet.get(i), opens,
                    opens.plus(Duration.ofHours(Math.min(left, perVehicle)))));
        }
        return times;
    }

    private void saveClosedTicket(Vehicle vehicle, Instant openedAt, Instant closedAt) {
        MaintenanceTicket ticket = new MaintenanceTicket(vehicle, TicketOrigin.STAFF, openedAt,
                maintenanceProperties.ticketSla());
        ticket.close(closedAt);
        maintenanceTicketRepository.save(ticket);
    }

    private void saveEndedTrip(Vehicle vehicle, Instant startedAt, Instant endedAt) {
        Trip trip = new Trip(RIDER, vehicle, startedAt);
        trip.start(startedAt, MAX_TRIP_MINUTES);
        trip.end(endedAt, station, NO_COST);
        tripRepository.save(trip);
    }

    private void reportReadingProcessedAfter(Vehicle vehicle, Instant timestamp, int lagSeconds) {
        clock.setInstant(timestamp.plusSeconds(lagSeconds));
        telemetry.reportReading(new TelemetryReading(vehicle.getCode(), timestamp, BATTERY,
                CENTRE, true, null));
    }

    private Instant at(LocalDateTime time) {
        return time.atZone(indicatorsProperties.timeZone()).toInstant();
    }

    private record VehicleTime(Vehicle vehicle, Instant start, Instant end) {
    }
}
