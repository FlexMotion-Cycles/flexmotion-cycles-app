package pt.ua.tqs.flexmotion_cycles.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * BR15: below the critical battery level (%) telemetry opens a battery-swap task.
 *
 * @param criticalLevel lowest battery level (%) that does not need a swap
 */
@Validated
@ConfigurationProperties("flexmotion.battery-swap")
public record BatterySwapProperties(@Min(1) @Max(100) int criticalLevel) {
}
