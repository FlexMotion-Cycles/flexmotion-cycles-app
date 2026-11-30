package pt.ua.tqs.flexmotion_cycles.config;

import java.time.Duration;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** BR3: failed logins in a row that lock the account, and for how long. */
@Validated
@ConfigurationProperties("flexmotion.login")
public record LoginProperties(
        @Positive int maxFailedAttempts,
        @NotNull @DurationMin(seconds = 1) Duration lockDuration) {
}