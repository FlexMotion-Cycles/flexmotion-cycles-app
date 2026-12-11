package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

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
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.DamageLiabilityService;

@WebMvcTest(DamageConfirmationController.class)
@Import(SecurityConfig.class)
class DamageConfirmationControllerTest {

    private static final String TECHNICIAN = "bruno@flexmotion.test";
    private static final BigDecimal REPAIR_COST = new BigDecimal("40.00");

    private final MockMvc mockMvc;

    @MockitoBean
    private DamageLiabilityService damageLiabilityService;

    @Autowired
    DamageConfirmationControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = TECHNICIAN, roles = "OPERATOR")
    @Requirement("FM-39")
    void technicianConfirmsTheDamage() throws Exception {
        MaintenanceTicket ticket = MaintenanceTicket.forStaff(
                new Vehicle("EB-01", VehicleType.E_BIKE, null), "Broken mudguard",
                Instant.parse("2026-11-30T10:00:00Z"), Duration.ofHours(48));
        ticket.confirmDamage(new User("Rui", "rui@valeclaro.test", "hash",
                LocalDate.of(1990, 1, 1)), REPAIR_COST);
        when(damageLiabilityService.confirmDamage(TECHNICIAN, 1L, REPAIR_COST))
                .thenReturn(ticket);

        confirm("{\"repairCost\": 40.00}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liableUser").value("rui@valeclaro.test"))
                .andExpect(jsonPath("$.repairCost").value(40.00));
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-39")
    void endUserCannotConfirmTheDamage() throws Exception {
        confirm("{\"repairCost\": 40.00}").andExpect(status().isForbidden());

        verifyNoInteractions(damageLiabilityService);
    }

    @Test
    @WithMockUser(username = TECHNICIAN, roles = "OPERATOR")
    @Requirement("FM-39")
    void repairCostMustBePositive() throws Exception {
        confirm("{\"repairCost\": 0}").andExpect(status().isBadRequest());

        verifyNoInteractions(damageLiabilityService);
    }

    private ResultActions confirm(String body) throws Exception {
        return mockMvc.perform(post("/api/maintenance-tickets/{id}/damage-confirmation", 1L)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
