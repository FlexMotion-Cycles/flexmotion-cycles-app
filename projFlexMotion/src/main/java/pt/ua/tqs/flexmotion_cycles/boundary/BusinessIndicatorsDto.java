package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

import pt.ua.tqs.flexmotion_cycles.services.BusinessIndicators;

public record BusinessIndicatorsDto(BigDecimal utilisationPercent, BigDecimal availabilityPercent,
        BigDecimal availabilityTargetPercent, Boolean availabilityTargetMet, BigDecimal usesPerDay,
        BigDecimal meanTimeToRepairHours, BigDecimal repairSlaHours, Boolean repairSlaMet) {

    private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
    private static final int SCALE = 2;

    static BusinessIndicatorsDto from(BusinessIndicators indicators) {
        return new BusinessIndicatorsDto(indicators.utilisation(), indicators.availability(),
                indicators.availabilityTarget(), indicators.availabilityTargetMet(),
                indicators.usesPerDay(), hours(indicators.meanTimeToRepair()),
                hours(indicators.repairSla()), indicators.repairSlaMet());
    }

    private static BigDecimal hours(Duration duration) {
        return duration == null ? null : BigDecimal.valueOf(duration.toSeconds())
                .divide(SECONDS_PER_HOUR, SCALE, RoundingMode.HALF_UP);
    }
}
