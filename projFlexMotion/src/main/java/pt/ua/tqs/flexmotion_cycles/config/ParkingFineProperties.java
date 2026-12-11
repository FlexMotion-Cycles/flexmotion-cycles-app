package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** BR10: what an improper parking costs, as a fine plus the cost of recovering the vehicle. */
@Validated
@ConfigurationProperties("flexmotion.parking")
public record ParkingFineProperties(@NotNull @Positive BigDecimal fine,
        @NotNull @Positive BigDecimal recoveryFee) {

    /** The amount charged for one improper parking. */
    public BigDecimal total() {
        return fine.add(recoveryFee);
    }
}
