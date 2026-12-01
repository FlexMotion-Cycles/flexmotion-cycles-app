package pt.ua.tqs.flexmotion_cycles.services.exceptions;

import java.time.Instant;

/** BR3: too many failed logins in a row; no login is accepted until the lock ends. */
public class AccountLockedException extends RuntimeException {

    private final Instant lockedUntil;

    public AccountLockedException(Instant lockedUntil) {
        super("The account is locked after too many failed logins. Try again when the lock ends");
        this.lockedUntil = lockedUntil;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }
}