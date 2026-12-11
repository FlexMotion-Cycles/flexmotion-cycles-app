package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Duration;

public record BusinessIndicators(BigDecimal utilisation, BigDecimal availability,
        BigDecimal availabilityTarget, Boolean availabilityTargetMet, BigDecimal usesPerDay,
        Duration meanTimeToRepair, Duration repairSla, Boolean repairSlaMet) {
}
