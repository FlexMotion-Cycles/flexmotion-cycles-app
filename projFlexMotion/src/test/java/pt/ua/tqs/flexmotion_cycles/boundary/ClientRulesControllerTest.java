package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.RulesOfUse;
import pt.ua.tqs.flexmotion_cycles.services.RulesOfUseService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DockCapacityBelowDockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaxTripDurationOutOfRangeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;

@WebMvcTest(ClientRulesController.class)
@Import(SecurityConfig.class)
class ClientRulesControllerTest {

    private static final String RULES_URL = "/api/client/rules-of-use";
    private static final String STATION_RULES_URL = "/api/client/stations/7/rules";
    private static final Instant CHANGED_AT = Instant.parse("2026-11-22T10:30:00Z");
    private static final Set<VehicleType> EBIKES_ONLY = EnumSet.of(VehicleType.E_BIKE);
    private static final String EBIKES_AT_20_DOCKS = """
            {"dockCapacity": 20, "allowedTypes": ["E_BIKE"]}
            """;

    private final MockMvc mockMvc;

    @MockitoBean
    private RulesOfUseService rulesOfUseService;

    @Autowired
    ClientRulesControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @Requirement("FM-41")
    void clientManagerSeesTheRulesInForceWithTheNotice() throws Exception {
        when(rulesOfUseService.currentRules()).thenReturn(new RulesOfUse(90, null));

        mockMvc.perform(get(RULES_URL).with(clientManager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxTripMinutes").value(90))
                .andExpect(jsonPath("$.notice").value(RulesOfUseDto.CHANGES_APPLY_NOTICE));
    }

    @Test
    @Requirement("FM-41")
    void clientManagerSetsTheMaximumTripDuration() throws Exception {
        when(rulesOfUseService.changeMaxTripMinutes(120))
                .thenReturn(new RulesOfUse(120, CHANGED_AT));

        mockMvc.perform(put(RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxTripMinutes\": 120}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxTripMinutes").value(120))
                .andExpect(jsonPath("$.validFrom").value("2026-11-22T10:30:00Z"));
    }

    @Test
    @Requirement("FM-41")
    void maximumTripDurationOutsideTheLimitsIsABadRequest() throws Exception {
        when(rulesOfUseService.changeMaxTripMinutes(241))
                .thenThrow(new MaxTripDurationOutOfRangeException(241, 15, 240));

        mockMvc.perform(put(RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxTripMinutes\": 241}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Requirement("FM-41")
    void missingMaximumTripDurationIsABadRequest() throws Exception {
        mockMvc.perform(put(RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verify(rulesOfUseService, never()).changeMaxTripMinutes(anyInt());
    }

    /** Until the client manager sets them, a station allows every type of its service. */
    @Test
    @Requirement("FM-41")
    void clientManagerListsTheStationsWithTheirRules() throws Exception {
        when(rulesOfUseService.stations()).thenReturn(List.of(townHall(15)));

        mockMvc.perform(get("/api/client/stations").with(clientManager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Town Hall Square"))
                .andExpect(jsonPath("$[0].type").value("CONVENTIONAL"))
                .andExpect(jsonPath("$[0].dockCapacity").value(15))
                .andExpect(jsonPath("$[0].allowedTypes.length()").value(2));
    }

    @Test
    @Requirement("FM-41")
    void clientManagerSetsAStationsCapacityAndAllowedTypes() throws Exception {
        Station changed = townHall(20);
        changed.changeRulesOfUse(20, EBIKES_ONLY);
        when(rulesOfUseService.changeStationRules(7L, 20, EBIKES_ONLY)).thenReturn(changed);

        mockMvc.perform(put(STATION_RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EBIKES_AT_20_DOCKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dockCapacity").value(20))
                .andExpect(jsonPath("$.allowedTypes[0]").value("E_BIKE"));
    }

    @Test
    @Requirement("FM-41")
    void capacityBelowTheVehiclesDockedIsAConflict() throws Exception {
        when(rulesOfUseService.changeStationRules(7L, 20, EBIKES_ONLY))
                .thenThrow(new DockCapacityBelowDockedException(7L, 20, 21));

        mockMvc.perform(put(STATION_RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EBIKES_AT_20_DOCKS))
                .andExpect(status().isConflict());
    }

    @Test
    @Requirement("FM-41")
    void rulesOfAnUnknownStationAreNotFound() throws Exception {
        when(rulesOfUseService.changeStationRules(7L, 20, EBIKES_ONLY))
                .thenThrow(new StationNotFoundException(7L));

        mockMvc.perform(put(STATION_RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(EBIKES_AT_20_DOCKS))
                .andExpect(status().isNotFound());
    }

    @Test
    @Requirement("FM-41")
    void stationRulesWithoutAllowedTypesAreABadRequest() throws Exception {
        mockMvc.perform(put(STATION_RULES_URL).with(clientManager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dockCapacity\": 20, \"allowedTypes\": []}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Requirement("FM-41")
    void operatorCannotChangeTheRulesOfUse() throws Exception {
        mockMvc.perform(put(RULES_URL).with(user("sofia").roles("OPERATOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"maxTripMinutes\": 90}"))
                .andExpect(status().isForbidden());
        verify(rulesOfUseService, never()).changeMaxTripMinutes(anyInt());
    }

    private static RequestPostProcessor clientManager() {
        return user("paulo").roles("CLIENT_MANAGER");
    }

    private static Station townHall(int dockCapacity) {
        return Station.conventional("Town Hall Square", new GeoPoint(40.6405, -8.6538),
                dockCapacity, 10.0);
    }
}