package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

/** Support needs through the full stack, with PostgreSQL (US-17). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SupportNeedApiIT {

    private static final String PREFIX = "Support IT ";
    private static final String TRANSFER = PREFIX + "help with the transfer";
    private static final String OWN_WHEELCHAIR = PREFIX + "rides in their own wheelchair";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SupportNeedRepository supportNeedRepository;

    @BeforeEach
    @AfterEach
    void removeTheNeedsOfThisTest() {
        supportNeedRepository.deleteAll(supportNeedRepository.findAll().stream()
                .filter(need -> need.getName().startsWith(PREFIX))
                .toList());
    }

    @Test
    @Requirement("FM-35")
    void refusesASecondSupportNeedWithTheSameNameWhateverItsCase() throws Exception {
        supportNeedRepository.save(new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE)));

        mockMvc.perform(post("/api/client/support-needs")
                        .with(user("paulo").roles("CLIENT_MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"" + TRANSFER.toUpperCase()
                                + "\", \"eligibleTypes\": [\"ADAPTED_TRICYCLE\"]}"))
                .andExpect(status().isConflict());
    }

    @Test
    @Requirement("FM-35")
    void endUserSeesTheSupportNeedsOfEachAccessibleType() throws Exception {
        SupportNeed transfer = supportNeedRepository.save(new SupportNeed(TRANSFER,
                Set.of(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE)));
        SupportNeed ownWheelchair = supportNeedRepository.save(
                new SupportNeed(OWN_WHEELCHAIR, Set.of(VehicleType.WHEELCHAIR_BIKE)));

        mockMvc.perform(get("/api/accessible-vehicle-types")
                        .with(user("helena").roles("END_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'WHEELCHAIR_BIKE')].supportNeeds[*].id")
                        .value(contains(ownWheelchair.getId().intValue())))
                .andExpect(jsonPath("$[?(@.type == 'HANDBIKE')].supportNeeds[*].name")
                        .value(contains(TRANSFER)))
                .andExpect(jsonPath("$[?(@.type == 'ADAPTED_TRICYCLE')].supportNeeds[*].id")
                        .value(contains(transfer.getId().intValue())));
    }
}
