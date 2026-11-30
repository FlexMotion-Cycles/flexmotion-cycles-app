package pt.ua.tqs.flexmotion_cycles.config;

import java.time.Duration;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties("flexmotion.maintenance")
public record MaintenanceProperties(
        @NotNull @DurationMin(hours = 1) Duration ticketSla,
        @NotNull @DurationMin(seconds = 1) Duration damageReportWindow) {
}
