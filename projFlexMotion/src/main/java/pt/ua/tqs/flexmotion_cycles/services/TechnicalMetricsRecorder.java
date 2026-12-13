package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import pt.ua.tqs.flexmotion_cycles.data.MetricsSampleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MetricsSample;

@Service
public class TechnicalMetricsRecorder {

    private final MetricsSampleRepository metricsSampleRepository;
    private final Clock clock;

    private long requests;
    private long serverErrors;
    private long totalLatencyMillis;
    private long telemetryReadings;
    private long totalTelemetryLagMillis;
    private long maxTelemetryLagMillis;

    public TechnicalMetricsRecorder(MetricsSampleRepository metricsSampleRepository,
            Clock clock) {
        this.metricsSampleRepository = metricsSampleRepository;
        this.clock = clock;
    }

    public synchronized void recordRequest(Duration latency, boolean serverError) {
        requests++;
        if (serverError) {
            serverErrors++;
        }
        totalLatencyMillis += latency.toMillis();
    }

    public synchronized void recordTelemetryLag(Duration lag) {
        long lagMillis = Math.max(0, lag.toMillis());
        telemetryReadings++;
        totalTelemetryLagMillis += lagMillis;
        maxTelemetryLagMillis = Math.max(maxTelemetryLagMillis, lagMillis);
    }

    @Scheduled(fixedDelayString = "${flexmotion.indicators.sample-interval}")
    public void saveSample() {
        takeSample().ifPresent(metricsSampleRepository::save);
    }

    private synchronized Optional<MetricsSample> takeSample() {
        if (requests == 0 && telemetryReadings == 0) {
            return Optional.empty();
        }
        MetricsSample sample = new MetricsSample(clock.instant(), requests, serverErrors,
                totalLatencyMillis, telemetryReadings, totalTelemetryLagMillis,
                maxTelemetryLagMillis);
        requests = 0;
        serverErrors = 0;
        totalLatencyMillis = 0;
        telemetryReadings = 0;
        totalTelemetryLagMillis = 0;
        maxTelemetryLagMillis = 0;
        return Optional.of(sample);
    }
}
