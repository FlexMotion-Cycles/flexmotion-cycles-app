package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.services.BusinessIndicators;
import pt.ua.tqs.flexmotion_cycles.services.ContractIndicatorsService;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalIndicators;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalIndicatorsService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidIndicatorsPeriodException;

@WebMvcTest(ContractIndicatorsController.class)
@Import(SecurityConfig.class)
class ContractIndicatorsControllerTest {

    private static final String INDICATORS_URL = "/api/client/indicators";
    private static final LocalDate FROM = LocalDate.of(2026, 10, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    private final MockMvc mockMvc;

    @MockitoBean
    private ContractIndicatorsService contractIndicatorsService;

    @MockitoBean
    private TechnicalIndicatorsService technicalIndicatorsService;

    @Autowired
    ContractIndicatorsControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @Requirement("FM-42")
    void clientManagerSeesTheBusinessAndTechnicalIndicatorsOfThePeriod() throws Exception {
        when(contractIndicatorsService.businessIndicators(FROM, TO)).thenReturn(
                new BusinessIndicators(new BigDecimal("12.50"), new BigDecimal("93.00"),
                        new BigDecimal("90.00"), true, new BigDecimal("448.00"),
                        Duration.ofHours(48).plusMinutes(1), Duration.ofHours(48), false));
        when(technicalIndicatorsService.technicalIndicators(FROM, TO)).thenReturn(
                new TechnicalIndicators(200, new BigDecimal("150.00"), new BigDecimal("0.50"),
                        2, new BigDecimal("2.00"), new BigDecimal("3.00")));

        mockMvc.perform(get(INDICATORS_URL).param("from", FROM.toString())
                        .param("to", TO.toString()).with(clientManager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-10-01"))
                .andExpect(jsonPath("$.business.availabilityPercent").value(93.00))
                .andExpect(jsonPath("$.business.availabilityTargetMet").value(true))
                .andExpect(jsonPath("$.business.usesPerDay").value(448.00))
                .andExpect(jsonPath("$.business.meanTimeToRepairHours").value(48.02))
                .andExpect(jsonPath("$.business.repairSlaHours").value(48.00))
                .andExpect(jsonPath("$.business.repairSlaMet").value(false))
                .andExpect(jsonPath("$.technical.errorRatePercent").value(0.50))
                .andExpect(jsonPath("$.technical.maxTelemetryLagSeconds").value(3.00));
    }

    @Test
    @Requirement("FM-42")
    void aPeriodTheServiceRefusesIsABadRequest() throws Exception {
        when(contractIndicatorsService.businessIndicators(TO, FROM))
                .thenThrow(new InvalidIndicatorsPeriodException(TO, FROM));

        mockMvc.perform(get(INDICATORS_URL).param("from", TO.toString())
                        .param("to", FROM.toString()).with(clientManager()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Requirement("FM-42")
    void aPeriodWithoutItsEndIsABadRequest() throws Exception {
        mockMvc.perform(get(INDICATORS_URL).param("from", FROM.toString())
                        .with(clientManager()))
                .andExpect(status().isBadRequest());
    }

    private static RequestPostProcessor clientManager() {
        return user("paulo").roles("CLIENT_MANAGER");
    }
}
