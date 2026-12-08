package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Accessible booking: its fixed price (BR20) and the time zone of the booked day and times and
 * of the technician hours. The maximum duration is the maximum trip duration (BR17, BR18).
 */
@Validated
@ConfigurationProperties("flexmotion.accessible-booking")
public record AccessibleBookingProperties(
        @NotNull @Positive BigDecimal price,
        @NotNull ZoneId timeZone) {
}
