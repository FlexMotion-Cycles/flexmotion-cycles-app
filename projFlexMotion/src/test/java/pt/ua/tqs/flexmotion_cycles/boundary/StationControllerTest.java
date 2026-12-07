package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.StationAvailability;
import pt.ua.tqs.flexmotion_cycles.services.StationAvailabilityService;
import pt.ua.tqs.flexmotion_cycles.services.StationService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidVehicleTypeException;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

@WebMvcTest(StationController.class)
@Import(SecurityConfig.class)
class StationControllerTest {

    private final MockMvc mockMvc;

    @MockitoBean
    private StationAvailabilityService stationAvailabilityService;

    @MockitoBean
    private StationService stationService;

    @Autowired
    StationControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @Requirement("FM-27")
    void listsStationsWithFreeDocksAndEbikesForEndUser() throws Exception {
        Station central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
        Vehicle ebike = new Vehicle("EB-01", VehicleType.E_BIKE, 20, central);
        when(stationAvailabilityService.findConventionalStations())
                .thenReturn(List.of(new StationAvailability(central, 7, List.of(ebike))));

        mockMvc.perform(get("/api/stations").with(user("ines").roles("END_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Central"))
                .andExpect(jsonPath("$[0].freeDocks").value(7))
                .andExpect(jsonPath("$[0].availableEbikes[0].code").value("EB-01"))
                .andExpect(jsonPath("$[0].availableEbikes[0].batteryLevel").value(20));
    }

    @Test
    @Requirement("FM-27")
    void stationWithoutAvailableEbikesShowsAnEmptyList() throws Exception {
        Station central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
        when(stationAvailabilityService.findConventionalStations())
                .thenReturn(List.of(new StationAvailability(central, 10, List.of())));

            mockMvc.perform(get("/api/stations").with(user("ines").roles("END_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].availableEbikes").isEmpty());
    }

    @Test
    @Requirement("FM-34")
    void listsAccessibleHubsWithAccessTechnicianHoursAndVehicles() throws Exception {
        Station marginal = Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        Vehicle handbike = new Vehicle("HB-01", VehicleType.HANDBIKE, 10, marginal);
        when(stationAvailabilityService.findAccessibleStations())
                .thenReturn(List.of(new StationAvailability(marginal, 3, List.of(handbike))));

        mockMvc.perform(get("/api/stations/accessible").with(user("rui").roles("END_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Marginal"))
                .andExpect(jsonPath("$[0].freeDocks").value(3))
                .andExpect(jsonPath("$[0].stepFreeAccess").value(true))
                .andExpect(jsonPath("$[0].technicianFrom").value("09:00:00"))
                .andExpect(jsonPath("$[0].technicianTo").value("18:00:00"))
                .andExpect(jsonPath("$[0].availableVehicles[0].code").value("HB-01"))
                .andExpect(jsonPath("$[0].availableVehicles[0].type").value("HANDBIKE"));
    }

    @Test
    @Requirement("FM-34")
    void filtersAccessibleHubsByTheRequestedType() throws Exception {
        mockMvc.perform(get("/api/stations/accessible").param("type", "HANDBIKE")
                        .with(user("rui").roles("END_USER")))
                .andExpect(status().isOk());

        verify(stationAvailabilityService).findAccessibleStations(VehicleType.HANDBIKE);
    }

    /** BR19: a conventional type is a bad request in the accessible search. */
    @Test
    @Requirement("FM-34")
    void refusesAConventionalTypeAsABadRequest() throws Exception {
        when(stationAvailabilityService.findAccessibleStations(VehicleType.E_BIKE)).thenThrow(
                new InvalidVehicleTypeException("E_BIKE is not an accessible vehicle type"));

        mockMvc.perform(get("/api/stations/accessible").param("type", "E_BIKE")
                        .with(user("rui").roles("END_USER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("E_BIKE is not an accessible vehicle type"));
    }

    @Test
    @Requirement("FM-34")
    void refusesAnUnknownTypeAsABadRequest() throws Exception {
        mockMvc.perform(get("/api/stations/accessible").param("type", "SCOOTER")
                        .with(user("rui").roles("END_USER")))
                .andExpect(status().isBadRequest());
    }
}
