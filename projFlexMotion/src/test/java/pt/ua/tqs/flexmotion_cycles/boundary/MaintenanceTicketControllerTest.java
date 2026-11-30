package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.MaintenanceTicketService;

@WebMvcTest(MaintenanceTicketController.class)
@Import(SecurityConfig.class)
class MaintenanceTicketControllerTest {

    private static final String DESCRIPTION = "Flat tyre";

    private final MockMvc mockMvc;

    @MockitoBean
    private MaintenanceTicketService maintenanceTicketService;

    @Autowired
    MaintenanceTicketControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-38")
    void operatorOpensTicket() throws Exception {
        when(maintenanceTicketService.openByStaff("EB-01", DESCRIPTION))
                .thenReturn(MaintenanceTicket.forStaff(
                        new Vehicle("EB-01", VehicleType.E_BIKE, null), DESCRIPTION,
                        Instant.parse("2026-11-30T10:00:00Z"), Duration.ofHours(48)));

        open()
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.origin").value("STAFF"))
                .andExpect(jsonPath("$.deadline").value("2026-12-02T10:00:00Z"));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-38")
    void endUserCannotOpenTicket() throws Exception {
        open().andExpect(status().isForbidden());

        verifyNoInteractions(maintenanceTicketService);
    }

    private ResultActions open() throws Exception {
        return mockMvc.perform(post("/api/maintenance-tickets")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vehicleCode\": \"EB-01\", \"description\": \"" + DESCRIPTION + "\"}"));
    }
}
