package pt.ua.tqs.flexmotion_cycles.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "metrics_samples")
public class MetricsSample {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Instant recordedAt;

    private long requests;

    private long serverErrors;

    private long totalLatencyMillis;

    private long telemetryReadings;

    private long totalTelemetryLagMillis;

    private long maxTelemetryLagMillis;

    protected MetricsSample() {
    }

    public MetricsSample(Instant recordedAt, long requests, long serverErrors,
            long totalLatencyMillis, long telemetryReadings, long totalTelemetryLagMillis,
            long maxTelemetryLagMillis) {
        this.recordedAt = recordedAt;
        this.requests = requests;
        this.serverErrors = serverErrors;
        this.totalLatencyMillis = totalLatencyMillis;
        this.telemetryReadings = telemetryReadings;
        this.totalTelemetryLagMillis = totalTelemetryLagMillis;
        this.maxTelemetryLagMillis = maxTelemetryLagMillis;
    }

    public Long getId() {
        return id;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public long getRequests() {
        return requests;
    }

    public long getServerErrors() {
        return serverErrors;
    }

    public long getTotalLatencyMillis() {
        return totalLatencyMillis;
    }

    public long getTelemetryReadings() {
        return telemetryReadings;
    }

    public long getTotalTelemetryLagMillis() {
        return totalTelemetryLagMillis;
    }

    public long getMaxTelemetryLagMillis() {
        return maxTelemetryLagMillis;
    }
}
