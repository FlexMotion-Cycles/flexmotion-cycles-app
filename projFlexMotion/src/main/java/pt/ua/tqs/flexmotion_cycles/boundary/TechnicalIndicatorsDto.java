package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;

import pt.ua.tqs.flexmotion_cycles.services.TechnicalIndicators;

public record TechnicalIndicatorsDto(long requests, BigDecimal meanLatencyMillis,
        BigDecimal errorRatePercent, long telemetryReadings, BigDecimal meanTelemetryLagSeconds,
        BigDecimal maxTelemetryLagSeconds) {

    static TechnicalIndicatorsDto from(TechnicalIndicators indicators) {
        return new TechnicalIndicatorsDto(indicators.requests(), indicators.meanLatencyMillis(),
                indicators.errorRate(), indicators.telemetryReadings(),
                indicators.meanTelemetryLagSeconds(), indicators.maxTelemetryLagSeconds());
    }
}
