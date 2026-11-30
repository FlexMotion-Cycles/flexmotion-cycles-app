package pt.ua.tqs.flexmotion_cycles.boundary;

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
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.MaintenanceTicketService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageReportRefusedException;

@WebMvcTest(DamageReportController.class)
@Import(SecurityConfig.class)
class DamageReportControllerTest {

    private static final String DESCRIPTION = "Broken brake lever";

    private final MockMvc mockMvc;

    @MockitoBean
    private MaintenanceTicketService maintenanceTicketService;

    @Autowired
    DamageReportControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-38")
    void reportReturnsCreatedTicket() throws Exception {
        Station central = new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
        Trip trip = new Trip("ines", new Vehicle("EB-01", VehicleType.E_BIKE, 80, central),
                Instant.parse("2026-11-30T10:00:00Z"));
        when(maintenanceTicketService.reportDamage("ines", 7L, DESCRIPTION))
                .thenReturn(MaintenanceTicket.forDamageReport(trip, DESCRIPTION,
                        Instant.parse("2026-11-30T10:03:00Z"), Duration.ofHours(48)));

        report(7L)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$.origin").value("USER_REPORT"))
                .andExpect(jsonPath("$.deadline").value("2026-12-02T10:03:00Z"));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-38")
    void refusedReportReturnsConflict() throws Exception {
        when(maintenanceTicketService.reportDamage("ines", 7L, DESCRIPTION))
                .thenThrow(new DamageReportRefusedException(7L));

        report(7L).andExpect(status().isConflict());
    }

    private ResultActions report(Long tripId) throws Exception {
        return mockMvc.perform(post("/api/trips/{tripId}/damage-reports", tripId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\": \"" + DESCRIPTION + "\"}"));
    }
}
