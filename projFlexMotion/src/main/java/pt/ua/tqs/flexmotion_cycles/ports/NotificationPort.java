package pt.ua.tqs.flexmotion_cycles.ports;

/** Messages sent to the users. Adapters: SMTP (Mailpit in Docker) and an in-memory fake. */
public interface NotificationPort {

    /**
     * Sends the link that confirms the account's email (US-01, BR2).
     *
     * @throws pt.ua.tqs.flexmotion_cycles.services.exceptions.NotificationFailedException if
     *         the message cannot be sent
     */
    void sendEmailConfirmation(String email, String name, String confirmationLink);
}