package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.MetricsSampleRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.MetricsSample;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ContractIndicatorsApiIT {

    private static final String INDICATORS_URL = "/api/client/indicators";
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate DAY = LocalDate.of(2025, 3, 10);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StationRepository stationRepository;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Autowired
    private MetricsSampleRepository metricsSampleRepository;

    private Station station;
    private Vehicle vehicle;
    private MaintenanceTicket ticket;

    @BeforeEach
    void setUp() {
        station = stationRepository.save(Station.conventional("Indicators IT Central",
                new GeoPoint(40.6405, -8.6538), 10, 10.0));
        vehicle = vehicleRepository.save(new Vehicle("IN-01", VehicleType.E_BIKE, station));
        MaintenanceTicket repaired =
                new MaintenanceTicket(vehicle, TicketOrigin.STAFF, at(8), Duration.ofHours(48));
        repaired.close(at(10));
        ticket = maintenanceTicketRepository.save(repaired);
        metricsSampleRepository.save(new MetricsSample(at(12), 4, 1, 800, 2, 3000, 2000));
    }

    @AfterEach
    void cleanUp() {
        metricsSampleRepository.deleteAll();
        maintenanceTicketRepository.deleteById(ticket.getId());
        vehicleRepository.deleteById(vehicle.getId());
        stationRepository.deleteById(station.getId());
    }

    @Test
    @Requirement("FM-42")
    void clientManagerGetsTheIndicatorsOfThePeriodFromTheStoredData() throws Exception {
        mockMvc.perform(get(INDICATORS_URL).param("from", DAY.toString())
                        .param("to", DAY.toString()).with(clientManager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business.meanTimeToRepairHours").value(2.00))
                .andExpect(jsonPath("$.business.repairSlaMet").value(true))
                .andExpect(jsonPath("$.business.availabilityTargetPercent").value(90.00))
                .andExpect(jsonPath("$.technical.requests").value(4))
                .andExpect(jsonPath("$.technical.meanLatencyMillis").value(200.00))
                .andExpect(jsonPath("$.technical.errorRatePercent").value(25.00))
                .andExpect(jsonPath("$.technical.meanTelemetryLagSeconds").value(1.50))
                .andExpect(jsonPath("$.technical.maxTelemetryLagSeconds").value(2.00));
    }

    @Test
    @Requirement("FM-42")
    void aPeriodEndingAfterTodayIsRefused() throws Exception {
        mockMvc.perform(get(INDICATORS_URL).param("from", DAY.toString())
                        .param("to", LocalDate.now(LISBON).plusDays(2).toString())
                        .with(clientManager()))
                .andExpect(status().isBadRequest());
    }

    private static Instant at(int hour) {
        return DAY.atTime(hour, 0).atZone(LISBON).toInstant();
    }

    private static RequestPostProcessor clientManager() {
        return user("paulo").roles("CLIENT_MANAGER");
    }
}
