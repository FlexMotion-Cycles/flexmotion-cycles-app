package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.StationService;

@WebMvcTest(AdminStationController.class)
@Import(SecurityConfig.class)
class AdminStationControllerTest {

    private static final String TECHNICIAN_URL =
            "/api/admin/stations/{stationId}/technicians/{userId}";
    private static final Long HUB_ID = 4L;
    private static final Long BRUNO_ID = 9L;
    private static final RequestPostProcessor ADMIN = user("admin").roles("ADMIN");

    private final MockMvc mockMvc;

    @MockitoBean
    private StationService stationService;

    @Autowired
    AdminStationControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    private static Station marginal() {
        Station hub = Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        ReflectionTestUtils.setField(hub, "id", HUB_ID);
        return hub;
    }

    private static User operator(String name, String email) {
        User operator = new User(name, email, "hash", LocalDate.of(1994, 3, 2));
        operator.changeRole(Role.OPERATOR);
        return operator;
    }

    @Test
    @Requirement("FM-35")
    void listsTheHubsWithTheirTechniciansByName() throws Exception {
        Station hub = marginal();
        hub.addTechnician(operator("Marta Silva", "marta@valeclaro.test"));
        hub.addTechnician(operator("Bruno Lopes", "bruno@valeclaro.test"));
        when(stationService.hubsWithTechnicians()).thenReturn(List.of(hub));

        mockMvc.perform(get("/api/admin/hubs").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].stationName").value("Marginal"))
                .andExpect(jsonPath("$[0].technicians[*].name",
                        contains("Bruno Lopes", "Marta Silva")));
    }

    @Test
    @Requirement("FM-35")
    void operatorCannotListTheHubs() throws Exception {
        mockMvc.perform(get("/api/admin/hubs").with(user("sofia").roles("OPERATOR")))
                .andExpect(status().isForbidden());
    }

    @Test
    @Requirement("FM-35")
    void assignsATechnicianAndShowsTheHubsTechnicians() throws Exception {
        Station hub = marginal();
        hub.addTechnician(operator("Marta Silva", "marta@valeclaro.test"));
        hub.addTechnician(operator("Bruno Lopes", "bruno@valeclaro.test"));
        when(stationService.assignTechnician(HUB_ID, BRUNO_ID)).thenReturn(hub);

        mockMvc.perform(put(TECHNICIAN_URL, HUB_ID, BRUNO_ID).with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stationId").value(HUB_ID))
                .andExpect(jsonPath("$.stationName").value("Marginal"))
                .andExpect(jsonPath("$.technicians[*].email")
                        .value(contains("bruno@valeclaro.test", "marta@valeclaro.test")));
    }

    @Test
    @Requirement("FM-35")
    void removesATechnician() throws Exception {
        when(stationService.removeTechnician(HUB_ID, BRUNO_ID)).thenReturn(marginal());

        mockMvc.perform(delete(TECHNICIAN_URL, HUB_ID, BRUNO_ID).with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technicians").value(empty()));
    }
}