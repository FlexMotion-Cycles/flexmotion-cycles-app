package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Accessible booking: its fixed price (BR20), the time zone of the booked day and times and of
 * the technician hours, and how long after the booked start a passenger who has not arrived can
 * be marked as no-show (BR22). The maximum duration is the maximum trip duration (BR17, BR18).
 */
@Validated
@ConfigurationProperties("flexmotion.accessible-booking")
public record AccessibleBookingProperties(
        @NotNull @Positive BigDecimal price,
        @NotNull ZoneId timeZone,
        @NotNull @DurationMin(seconds = 1) Duration noShowWait) {
}
