package pt.ua.tqs.flexmotion_cycles.adapters.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Sender of the emails; the SMTP server itself is set with spring.mail.host and port. */
@Validated
@ConfigurationProperties("flexmotion.notification.smtp")
public record SmtpNotificationProperties(@NotBlank @Email String from) {
}