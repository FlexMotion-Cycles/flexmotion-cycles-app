package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.IndicatorsProperties;
import pt.ua.tqs.flexmotion_cycles.data.MetricsSampleRepository;
import pt.ua.tqs.flexmotion_cycles.data.MetricsTotals;

@ExtendWith(MockitoExtension.class)
class TechnicalIndicatorsServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T00:00:00Z");
    private static final IndicatorsProperties INDICATORS = new IndicatorsProperties(
            ZoneId.of("Europe/Lisbon"), LocalTime.of(7, 0), LocalTime.of(22, 0),
            new BigDecimal("0.90"));

    @Mock
    private MetricsSampleRepository metricsSampleRepository;

    private TechnicalIndicatorsService service;

    @BeforeEach
    void setUp() {
        service = new TechnicalIndicatorsService(metricsSampleRepository, INDICATORS);
    }

    @Test
    @Requirement("FM-42")
    void computesTheLatencyErrorRateAndTelemetryLagOfThePeriod() {
        when(metricsSampleRepository.totalsBetween(START, END))
                .thenReturn(new MetricsTotals(200L, 1L, 30000L, 2L, 4000L, 3000L));

        TechnicalIndicators indicators = service.technicalIndicators(DAY, DAY);

        assertThat(indicators.requests()).isEqualTo(200);
        assertThat(indicators.meanLatencyMillis()).isEqualByComparingTo("150.00");
        assertThat(indicators.errorRate()).isEqualByComparingTo("0.50");
        assertThat(indicators.telemetryReadings()).isEqualTo(2);
        assertThat(indicators.meanTelemetryLagSeconds()).isEqualByComparingTo("2.00");
        assertThat(indicators.maxTelemetryLagSeconds()).isEqualByComparingTo("3.00");
    }

    @Test
    @Requirement("FM-42")
    void withoutRequestsOrReadingsThereIsNothingToMeasure() {
        when(metricsSampleRepository.totalsBetween(START, END))
                .thenReturn(new MetricsTotals(0L, 0L, 0L, 0L, 0L, 0L));

        TechnicalIndicators indicators = service.technicalIndicators(DAY, DAY);

        assertThat(indicators.meanLatencyMillis()).isNull();
        assertThat(indicators.errorRate()).isNull();
        assertThat(indicators.meanTelemetryLagSeconds()).isNull();
        assertThat(indicators.maxTelemetryLagSeconds()).isNull();
    }
}
