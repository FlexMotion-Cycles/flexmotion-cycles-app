package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Validated
@ConfigurationProperties("flexmotion.damage-liability")
public record DamageLiabilityProperties(@NotNull @PositiveOrZero BigDecimal recoveryFee) {
}
