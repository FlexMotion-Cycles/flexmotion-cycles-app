package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.User;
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
        when(maintenanceTicketService.openByStaff("EB-01", DESCRIPTION)).thenReturn(staffTicket());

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

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-38")
    void operatorListsTheOpenTicketsWithTheirDescription() throws Exception {
        when(maintenanceTicketService.openTickets()).thenReturn(List.of(staffTicket()));

        mockMvc.perform(get("/api/maintenance-tickets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].vehicleCode").value("EB-01"))
                .andExpect(jsonPath("$[0].description").value(DESCRIPTION))
                .andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].technician").isEmpty());
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-38")
    void operatorListsTheTechnicians() throws Exception {
        User bruno = new User("Bruno", "bruno@flexmotion.test", "hash", LocalDate.of(1990, 1, 1));
        bruno.changeRole(Role.OPERATOR);
        when(maintenanceTicketService.technicians()).thenReturn(List.of(bruno));

        mockMvc.perform(get("/api/maintenance-tickets/technicians"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Bruno"))
                .andExpect(jsonPath("$[0].email").value("bruno@flexmotion.test"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    @Test
    @WithMockUser(username = "ines", roles = "END_USER")
    @Requirement("FM-38")
    void endUserCannotListTickets() throws Exception {
        mockMvc.perform(get("/api/maintenance-tickets")).andExpect(status().isForbidden());

        verifyNoInteractions(maintenanceTicketService);
    }

    @Test
    @WithMockUser(username = "sofia", roles = "OPERATOR")
    @Requirement("FM-38")
    void operatorAssignsTechnician() throws Exception {
        User bruno = new User("Bruno", "bruno@flexmotion.test", "hash", LocalDate.of(1990, 1, 1));
        bruno.changeRole(Role.OPERATOR);
        MaintenanceTicket ticket = staffTicket();
        ticket.assignTo(bruno);
        when(maintenanceTicketService.assignTechnician(1L, 2L)).thenReturn(ticket);

        mockMvc.perform(put("/api/maintenance-tickets/{id}/technician", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"technicianId\": 2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.technician").value("bruno@flexmotion.test"));
    }

    @Test
    @WithMockUser(username = "bruno@flexmotion.test", roles = "OPERATOR")
    @Requirement("FM-38")
    void technicianClosesTicket() throws Exception {
        MaintenanceTicket ticket = staffTicket();
        ticket.close(Instant.parse("2026-11-30T12:00:00Z"));
        when(maintenanceTicketService.close("bruno@flexmotion.test", 1L)).thenReturn(ticket);

        mockMvc.perform(post("/api/maintenance-tickets/{id}/close", 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
    }

    private static MaintenanceTicket staffTicket() {
        return MaintenanceTicket.forStaff(new Vehicle("EB-01", VehicleType.E_BIKE, null),
                DESCRIPTION, Instant.parse("2026-11-30T10:00:00Z"), Duration.ofHours(48));
    }

    private ResultActions open() throws Exception {
        return mockMvc.perform(post("/api/maintenance-tickets")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"vehicleCode\": \"EB-01\", \"description\": \"" + DESCRIPTION + "\"}"));
    }
}