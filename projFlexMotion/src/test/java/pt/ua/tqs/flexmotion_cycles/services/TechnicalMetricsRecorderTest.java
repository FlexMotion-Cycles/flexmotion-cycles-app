package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.data.MetricsSampleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MetricsSample;

@ExtendWith(MockitoExtension.class)
class TechnicalMetricsRecorderTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private MetricsSampleRepository metricsSampleRepository;

    private TechnicalMetricsRecorder recorder;

    @BeforeEach
    void setUp() {
        recorder = new TechnicalMetricsRecorder(metricsSampleRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @Requirement("FM-42")
    void savesOneSampleWithTheRequestsAndReadingsRecordedSinceTheLastOne() {
        recorder.recordRequest(Duration.ofMillis(100), false);
        recorder.recordRequest(Duration.ofMillis(300), true);
        recorder.recordTelemetryLag(Duration.ofSeconds(1));
        recorder.recordTelemetryLag(Duration.ofSeconds(3));

        recorder.saveSample();

        ArgumentCaptor<MetricsSample> saved = ArgumentCaptor.forClass(MetricsSample.class);
        verify(metricsSampleRepository).save(saved.capture());
        MetricsSample sample = saved.getValue();
        assertThat(sample.getRecordedAt()).isEqualTo(NOW);
        assertThat(sample.getRequests()).isEqualTo(2);
        assertThat(sample.getServerErrors()).isEqualTo(1);
        assertThat(sample.getTotalLatencyMillis()).isEqualTo(400);
        assertThat(sample.getTelemetryReadings()).isEqualTo(2);
        assertThat(sample.getTotalTelemetryLagMillis()).isEqualTo(4000);
        assertThat(sample.getMaxTelemetryLagMillis()).isEqualTo(3000);
    }

    @Test
    @Requirement("FM-42")
    void startsANewSampleAfterSavingOne() {
        recorder.recordRequest(Duration.ofMillis(100), false);
        recorder.saveSample();
        recorder.recordTelemetryLag(Duration.ofSeconds(2));

        recorder.saveSample();

        ArgumentCaptor<MetricsSample> saved = ArgumentCaptor.forClass(MetricsSample.class);
        verify(metricsSampleRepository, times(2)).save(saved.capture());
        MetricsSample second = saved.getAllValues().get(1);
        assertThat(second.getRequests()).isZero();
        assertThat(second.getTelemetryReadings()).isEqualTo(1);
        assertThat(second.getMaxTelemetryLagMillis()).isEqualTo(2000);
    }

    @Test
    @Requirement("FM-42")
    void savesNothingWhenNothingWasRecorded() {
        recorder.saveSample();

        verify(metricsSampleRepository, never()).save(any());
    }
}
