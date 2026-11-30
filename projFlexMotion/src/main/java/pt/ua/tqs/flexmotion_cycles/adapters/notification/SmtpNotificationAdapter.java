package pt.ua.tqs.flexmotion_cycles.adapters.notification;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import pt.ua.tqs.flexmotion_cycles.ports.NotificationPort;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NotificationFailedException;

/** Sends the notifications as plain-text emails through SMTP (Mailpit in Docker Compose). */
@Component
@ConditionalOnProperty(name = "flexmotion.notification.adapter", havingValue = "smtp")
public class SmtpNotificationAdapter implements NotificationPort {

    static final String CONFIRMATION_SUBJECT = "Confirm your FlexMotion Cycles email";
    private static final String CONFIRMATION_TEXT = """
            Hello %s,

            Confirm your email to reserve e-bikes and start trips:
            %s

            The link works only once. If you did not create this account, ignore this email.

            FlexMotion Cycles
            """;

    private final JavaMailSender mailSender;
    private final SmtpNotificationProperties properties;

    public SmtpNotificationAdapter(JavaMailSender mailSender,
            SmtpNotificationProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public void sendEmailConfirmation(String email, String name, String confirmationLink) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.from());
        message.setTo(email);
        message.setSubject(CONFIRMATION_SUBJECT);
        message.setText(CONFIRMATION_TEXT.formatted(name, confirmationLink));
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            throw new NotificationFailedException("The confirmation email could not be sent",
                    exception);
        }
    }
}