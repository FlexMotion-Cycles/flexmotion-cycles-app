package pt.ua.tqs.flexmotion_cycles.adapters.notification;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import pt.ua.tqs.flexmotion_cycles.ports.NotificationPort;

/**
 * Keeps the messages in memory instead of sending them, for tests and demos without a mail
 * server. The link is also logged so it can be opened by hand.
 */
@Component
@ConditionalOnProperty(name = "flexmotion.notification.adapter", havingValue = "fake")
public class FakeNotificationAdapter implements NotificationPort {

    private static final Logger LOG = LoggerFactory.getLogger(FakeNotificationAdapter.class);

    /** A confirmation email that would have been sent. */
    public record EmailConfirmation(String email, String name, String link) {
    }

    private final List<EmailConfirmation> confirmations = new CopyOnWriteArrayList<>();

    @Override
    public void sendEmailConfirmation(String email, String name, String confirmationLink) {
        confirmations.add(new EmailConfirmation(email, name, confirmationLink));
        LOG.info("Email confirmation link (fake notification adapter): {}", confirmationLink);
    }

    public List<EmailConfirmation> emailConfirmations() {
        return List.copyOf(confirmations);
    }

    /** The link of the last confirmation email sent to this address, if any. */
    public Optional<String> lastConfirmationLinkFor(String email) {
        return confirmations.reversed().stream()
                .filter(confirmation -> confirmation.email().equals(email))
                .map(EmailConfirmation::link)
                .findFirst();
    }

    public void reset() {
        confirmations.clear();
    }
}