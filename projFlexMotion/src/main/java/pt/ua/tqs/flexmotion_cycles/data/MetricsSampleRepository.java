package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import pt.ua.tqs.flexmotion_cycles.domain.MetricsSample;

public interface MetricsSampleRepository extends JpaRepository<MetricsSample, Long> {

    @Query("""
            SELECT new pt.ua.tqs.flexmotion_cycles.data.MetricsTotals(
                COALESCE(SUM(s.requests), 0L), COALESCE(SUM(s.serverErrors), 0L),
                COALESCE(SUM(s.totalLatencyMillis), 0L), COALESCE(SUM(s.telemetryReadings), 0L),
                COALESCE(SUM(s.totalTelemetryLagMillis), 0L),
                COALESCE(MAX(s.maxTelemetryLagMillis), 0L))
            FROM MetricsSample s
            WHERE s.recordedAt >= :start AND s.recordedAt < :end
            """)
    MetricsTotals totalsBetween(@Param("start") Instant start, @Param("end") Instant end);
}
