package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties("flexmotion.indicators")
public record IndicatorsProperties(
        @NotNull ZoneId timeZone,
        @NotNull @DateTimeFormat(pattern = "HH:mm") LocalTime serviceHoursFrom,
        @NotNull @DateTimeFormat(pattern = "HH:mm") LocalTime serviceHoursTo,
        @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal availabilityTarget) {
}
