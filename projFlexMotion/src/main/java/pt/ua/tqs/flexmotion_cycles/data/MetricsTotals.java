package pt.ua.tqs.flexmotion_cycles.data;

public record MetricsTotals(Long requests, Long serverErrors, Long totalLatencyMillis,
        Long telemetryReadings, Long totalTelemetryLagMillis, Long maxTelemetryLagMillis) {
}
