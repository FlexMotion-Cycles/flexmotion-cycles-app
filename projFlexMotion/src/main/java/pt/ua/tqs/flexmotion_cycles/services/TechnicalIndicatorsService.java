package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.IndicatorsProperties;
import pt.ua.tqs.flexmotion_cycles.data.MetricsSampleRepository;
import pt.ua.tqs.flexmotion_cycles.data.MetricsTotals;

@Service
public class TechnicalIndicatorsService {

    private static final int SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MILLIS_PER_SECOND = BigDecimal.valueOf(1000);

    private final MetricsSampleRepository metricsSampleRepository;
    private final IndicatorsProperties indicatorsProperties;

    public TechnicalIndicatorsService(MetricsSampleRepository metricsSampleRepository,
            IndicatorsProperties indicatorsProperties) {
        this.metricsSampleRepository = metricsSampleRepository;
        this.indicatorsProperties = indicatorsProperties;
    }

    @Transactional(readOnly = true)
    public TechnicalIndicators technicalIndicators(LocalDate from, LocalDate to) {
        ZoneId zone = indicatorsProperties.timeZone();
        MetricsTotals totals = metricsSampleRepository.totalsBetween(
                from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant());
        BigDecimal requests = BigDecimal.valueOf(totals.requests());
        BigDecimal readings = BigDecimal.valueOf(totals.telemetryReadings());
        boolean hasRequests = totals.requests() > 0;
        boolean hasReadings = totals.telemetryReadings() > 0;

        return new TechnicalIndicators(totals.requests(),
                hasRequests ? divide(BigDecimal.valueOf(totals.totalLatencyMillis()), requests)
                        : null,
                hasRequests ? divide(BigDecimal.valueOf(totals.serverErrors()).multiply(HUNDRED),
                        requests) : null,
                totals.telemetryReadings(),
                hasReadings ? divide(BigDecimal.valueOf(totals.totalTelemetryLagMillis()),
                        readings.multiply(MILLIS_PER_SECOND)) : null,
                hasReadings ? divide(BigDecimal.valueOf(totals.maxTelemetryLagMillis()),
                        MILLIS_PER_SECOND) : null);
    }

    private static BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        return dividend.divide(divisor, SCALE, RoundingMode.HALF_UP);
    }
}
