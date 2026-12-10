package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.SupportNeedService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.SupportNeedNotFoundException;

@WebMvcTest(SupportNeedController.class)
@Import(SecurityConfig.class)
class SupportNeedControllerTest {

    private static final String NEEDS_URL = "/api/client/support-needs";
    private static final String TRANSFER = "Help with the transfer";
    private static final Long NEED_ID = 3L;
    private static final RequestPostProcessor PAULO = user("paulo").roles("CLIENT_MANAGER");

    private final MockMvc mockMvc;

    @MockitoBean
    private SupportNeedService supportNeedService;

    @Autowired
    SupportNeedControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    private static SupportNeed need(String name, Set<VehicleType> eligibleTypes) {
        SupportNeed need = new SupportNeed(name, eligibleTypes);
        ReflectionTestUtils.setField(need, "id", NEED_ID);
        return need;
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String json)
            throws Exception {
        return mockMvc.perform(request.with(PAULO).contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    @Test
    @Requirement("FM-35")
    void listsTheSupportNeedsWithTheirTypes() throws Exception {
        when(supportNeedService.list())
                .thenReturn(List.of(need(TRANSFER, Set.of(VehicleType.HANDBIKE))));

        mockMvc.perform(get(NEEDS_URL).with(PAULO))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(NEED_ID))
                .andExpect(jsonPath("$[0].name").value(TRANSFER))
                .andExpect(jsonPath("$[0].eligibleTypes").value(contains("HANDBIKE")));
    }

    @Test
    @Requirement("FM-35")
    void createsASupportNeed() throws Exception {
        when(supportNeedService.create(TRANSFER, Set.of(VehicleType.HANDBIKE)))
                .thenReturn(need(TRANSFER, Set.of(VehicleType.HANDBIKE)));

        send(post(NEEDS_URL), """
                {"name": "Help with the transfer", "eligibleTypes": ["HANDBIKE"]}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(NEED_ID))
                .andExpect(jsonPath("$.eligibleTypes").value(contains("HANDBIKE")));
    }

    @Test
    @Requirement("FM-35")
    void changesTheEligibleTypes() throws Exception {
        when(supportNeedService.changeEligibleTypes(NEED_ID, Set.of(VehicleType.WHEELCHAIR_BIKE)))
                .thenReturn(need(TRANSFER, Set.of(VehicleType.WHEELCHAIR_BIKE)));

        send(put(NEEDS_URL + "/" + NEED_ID), """
                {"eligibleTypes": ["WHEELCHAIR_BIKE"]}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eligibleTypes").value(contains("WHEELCHAIR_BIKE")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"eligibleTypes\": [\"HANDBIKE\"]}",
        "{\"name\": \"  \", \"eligibleTypes\": [\"HANDBIKE\"]}",
        "{\"name\": \"Help with the transfer\"}"
    })
    @Requirement("FM-35")
    void refusesARequestWithoutANameOrTypes(String json) throws Exception {
        send(post(NEEDS_URL), json).andExpect(status().isBadRequest());
        verify(supportNeedService, never()).create(anyString(), any());
    }

    /** Boundary of the name: 100 characters are accepted, 101 are refused. */
    @Test
    @Requirement("FM-35")
    void acceptsANameOf100CharactersAndRefuses101() throws Exception {
        String longest = "a".repeat(SupportNeed.NAME_MAX_LENGTH);
        when(supportNeedService.create(longest, Set.of(VehicleType.HANDBIKE)))
                .thenReturn(need(longest, Set.of(VehicleType.HANDBIKE)));

        send(post(NEEDS_URL), nameRequest(longest)).andExpect(status().isCreated());
        send(post(NEEDS_URL), nameRequest(longest + "a")).andExpect(status().isBadRequest());
    }

    private static String nameRequest(String name) {
        return "{\"name\": \"" + name + "\", \"eligibleTypes\": [\"HANDBIKE\"]}";
    }

    @Test
    @Requirement("FM-35")
    void anUnknownSupportNeedIsNotFound() throws Exception {
        when(supportNeedService.changeEligibleTypes(NEED_ID, Set.of(VehicleType.HANDBIKE)))
                .thenThrow(new SupportNeedNotFoundException(NEED_ID));

        send(put(NEEDS_URL + "/" + NEED_ID), """
                {"eligibleTypes": ["HANDBIKE"]}""")
                .andExpect(status().isNotFound());
    }
}
