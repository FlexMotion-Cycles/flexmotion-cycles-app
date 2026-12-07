package pt.ua.tqs.flexmotion_cycles.config;

import java.time.Duration;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;

/**
 * Maintenance SLA settings.
 *
 * @param ticketSla time from opening to the ticket's deadline (BR24)
 * @param damageReportWindow how long after unlocking or ending a trip damage can be reported
 *     (BR12)
 * @param slaAlertLead how long before its deadline a ticket without a technician raises an
 *     alert (BR24)
 */
@Validated
@ConfigurationProperties("flexmotion.maintenance")
public record MaintenanceProperties(
        @NotNull @DurationMin(hours = 1) Duration ticketSla,
        @NotNull @DurationMin(seconds = 1) Duration damageReportWindow,
        @NotNull @DurationMin(minutes = 1) Duration slaAlertLead) {
}
