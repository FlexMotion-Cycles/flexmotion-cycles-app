package pt.ua.tqs.flexmotion_cycles.config;

import java.time.Duration;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Access tokens issued at login (US-01). The secret comes from JWT_SECRET; when it is empty
 * (tests, local runs) a random key is used, so tokens end when the application stops.
 */
@Validated
@ConfigurationProperties("flexmotion.security.jwt")
public record JwtProperties(
        String secret,
        @NotBlank String issuer,
        @NotNull @DurationMin(minutes = 1) Duration ttl) {
}