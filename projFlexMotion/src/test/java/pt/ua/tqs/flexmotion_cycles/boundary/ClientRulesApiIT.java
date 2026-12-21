package pt.ua.tqs.flexmotion_cycles.boundary;

import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.ServicePolicyRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** Rules of use through the full stack, with PostgreSQL (US-23). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ClientRulesApiIT {

    private static final String RULES_URL = "/api/client/rules-of-use";
    private static final int DOCKED_VEHICLES = 12;
    /** Other tests may leave stations: the list is filtered to the one saved here. */
    private static final String TOWN_HALL = "$[?(@.name == 'Rules IT Town Hall')]";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ServicePolicyRepository servicePolicyRepository;

    @Autowired
    private StationRepository stationRepository;

    @Autowired
    private VehicleRepository vehicleRepository;

    private Station townHall;

    @BeforeEach
    void setUp() {
        servicePolicyRepository.deleteAll();
        townHall = stationRepository.save(Station.conventional("Rules IT Town Hall",
                new GeoPoint(40.6405, -8.6538), 15, 10.0));
        vehicleRepository.saveAll(IntStream.rangeClosed(1, DOCKED_VEHICLES)
                .mapToObj(n -> new Vehicle("RU-%02d".formatted(n), VehicleType.E_BIKE, townHall))
                .toList());
    }

    @AfterEach
    void cleanUp() {
        servicePolicyRepository.deleteAll();
        vehicleRepository.deleteAll(vehicleRepository.findAll().stream()
                .filter(vehicle -> vehicle.getCode().startsWith("RU-"))
                .toList());
        stationRepository.deleteById(townHall.getId());
    }

    @Test
    @Requirement("FM-41")
    void newMaximumTripDurationIsTheOneInForce() throws Exception {
        setMaxTripMinutes(120).andExpect(status().isOk());

        mockMvc.perform(get(RULES_URL).with(clientManager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxTripMinutes").value(120))
                .andExpect(jsonPath("$.validFrom").isNotEmpty());
        assertThat(servicePolicyRepository.count()).isEqualTo(1);
    }

    @Test
    @Requirement("FM-41")
    void maximumTripDurationAboveTheLimitIsRefusedAndNotSaved() throws Exception {
        setMaxTripMinutes(241).andExpect(status().isBadRequest());

        assertThat(servicePolicyRepository.count()).isZero();
    }

    @Test
    @Requirement("FM-41")
    void newCapacityAndAllowedTypesAreSaved() throws Exception {
        setStationRules(20).andExpect(status().isOk());

        Station saved = stationRepository.findById(townHall.getId()).orElseThrow();
        assertThat(saved.getDockCapacity()).isEqualTo(20);
        assertThat(saved.getAllowedTypes()).containsExactly(VehicleType.E_BIKE);
    }

    /** The allowed types are read outside the transaction (open-in-view is off). */
    @Test
    @Requirement("FM-41")
    void stationListShowsTheRulesSaved() throws Exception {
        setStationRules(20).andExpect(status().isOk());

        mockMvc.perform(get("/api/client/stations").with(clientManager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath(TOWN_HALL + ".dockCapacity").value(20))
                .andExpect(jsonPath(TOWN_HALL + ".allowedTypes[0]").value("E_BIKE"));
    }

    @Test
    @Requirement("FM-41")
    void capacityBelowTheVehiclesDockedIsRefusedAndNotSaved() throws Exception {
        setStationRules(DOCKED_VEHICLES - 1).andExpect(status().isConflict());

        assertThat(stationRepository.findById(townHall.getId()).orElseThrow().getDockCapacity())
                .isEqualTo(15);
    }

    private ResultActions setMaxTripMinutes(int minutes) throws Exception {
        return mockMvc.perform(put(RULES_URL).with(clientManager())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxTripMinutes\": " + minutes + "}"));
    }

    private ResultActions setStationRules(int dockCapacity) throws Exception {
        return mockMvc.perform(put("/api/client/stations/" + townHall.getId() + "/rules")
                .with(clientManager())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dockCapacity\": " + dockCapacity
                        + ", \"allowedTypes\": [\"E_BIKE\"]}"));
    }

    private static RequestPostProcessor clientManager() {
        return user("paulo").roles("CLIENT_MANAGER");
    }
}