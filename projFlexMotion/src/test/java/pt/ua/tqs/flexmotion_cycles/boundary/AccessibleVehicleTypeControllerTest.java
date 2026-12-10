package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.SupportNeedService;

@WebMvcTest(AccessibleVehicleTypeController.class)
@Import(SecurityConfig.class)
class AccessibleVehicleTypeControllerTest {

    private static final String TYPES_URL = "/api/accessible-vehicle-types";

    private final MockMvc mockMvc;

    @MockitoBean
    private SupportNeedService supportNeedService;

    @Autowired
    AccessibleVehicleTypeControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @Requirement("FM-34")
    void listsTheAccessibleTypesWithWhoTheySuit() throws Exception {
        Map<VehicleType, List<SupportNeed>> noNeeds = new LinkedHashMap<>();
        VehicleType.accessibleTypes().forEach(type -> noNeeds.put(type, List.of()));
        when(supportNeedService.byAccessibleType()).thenReturn(noNeeds);

        mockMvc.perform(get(TYPES_URL).with(user("rui").roles("END_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].type")
                        .value(contains("WHEELCHAIR_BIKE", "HANDBIKE", "ADAPTED_TRICYCLE")))
                .andExpect(jsonPath("$[1].description")
                        .value(VehicleType.HANDBIKE.getDescription()));
    }

    @Test
    @Requirement("FM-34")
    void onlyEndUsersSeeTheAccessibleTypes() throws Exception {
        mockMvc.perform(get(TYPES_URL).with(user("sofia").roles("OPERATOR")))
                .andExpect(status().isForbidden());
    }
}
