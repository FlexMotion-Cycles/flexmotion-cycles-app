package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;

public record TechnicalIndicators(long requests, BigDecimal meanLatencyMillis,
        BigDecimal errorRate, long telemetryReadings, BigDecimal meanTelemetryLagSeconds,
        BigDecimal maxTelemetryLagSeconds) {
}
