package pt.ua.tqs.flexmotion_cycles.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;

@Profile(DemoProperties.PROFILE)
@Validated
@ConfigurationProperties("flexmotion.demo")
public record DemoProperties(@NotBlank String password) {

    public static final String PROFILE = "demo";
}
