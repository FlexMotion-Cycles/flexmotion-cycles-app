package pt.ua.tqs.flexmotion_cycles.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * Sign-up rules (US-01): the minimum age on the registration date (BR1) and the web page the
 * confirmation link opens (its token is added as ?token=).
 */
@Validated
@ConfigurationProperties("flexmotion.signup")
public record SignUpProperties(
        @Positive int minimumAge,
        @NotBlank String confirmationUrl) {
}