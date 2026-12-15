package pt.ua.tqs.flexmotion_cycles.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A platform account with exactly one {@link Role} (US-02) and the data needed by the
 * registration and login rules (US-01, BR1–BR3). New accounts start as an active
 * {@link Role#END_USER} with an unverified e-mail and no failed logins.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    /** Login identifier; also the principal name seen by the controllers. */
    @Column(nullable = false, unique = true)
    private String email;

    /** Hash only; the plain password is never stored. */
    @Column(nullable = false)
    private String passwordHash;

    /** Used by the minimum age rule (BR1). */
    @Column(nullable = false)
    private LocalDate birthDate;

    /** An unverified account cannot reserve or start a trip (BR2). */
    @Column(nullable = false)
    private boolean emailVerified;

    /** One-time token of the confirmation link; removed once used, so it works only once. */
    @Column(unique = true)
    private String emailConfirmationToken;

    /** Consecutive failed logins (BR3). */
    @Column(nullable = false)
    private int failedLogins;

    /** End of the login lock (BR3); null while the account is not locked. */
    private Instant lockedUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    /** Optimistic locking: concurrent changes on the same user fail. */
    @Version
    private Long version;

    protected User() {
        // Required by JPA.
    }

    /** A new account is an active END_USER with an unverified e-mail and no failed logins. */
    public User(String name, String email, String passwordHash, LocalDate birthDate) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.birthDate = birthDate;
        this.emailVerified = false;
        this.failedLogins = 0;
        this.role = Role.END_USER;
        this.status = AccountStatus.ACTIVE;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public String getEmailConfirmationToken() {
        return emailConfirmationToken;
    }

    public int getFailedLogins() {
        return failedLogins;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Role getRole() {
        return role;
    }

    public AccountStatus getStatus() {
        return status;
    }

    /** Emails are kept trimmed and in lower case, so "Ines@X.pt" is the account "ines@x.pt". */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public void changeRole(Role newRole) {
        this.role = newRole;
    }

    /** BR2: the email waits for the link with this one-time token to be opened. */
    public void awaitEmailConfirmation(String token) {
        this.emailConfirmationToken = token;
    }

    /** BR2: the email is verified and the token removed, so the link works only once. */
    public void confirmEmail() {
        this.emailVerified = true;
        this.emailConfirmationToken = null;
    }

    public void ban() {
        this.status = AccountStatus.BANNED;
    }

    public boolean isBanned() {
        return status == AccountStatus.BANNED;
    }

    /** BR3: locked before lockedUntil; from that instant on, the account is unlocked. */
    public boolean isLockedAt(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /**
     * BR3: counts a wrong password. The attempt that reaches maxFailedAttempts locks the
     * account for lockDuration, and the count starts again for after the lock.
     */
    public void registerFailedLogin(Instant now, int maxFailedAttempts, Duration lockDuration) {
        failedLogins++;
        if (failedLogins >= maxFailedAttempts) {
            lockedUntil = now.plus(lockDuration);
            failedLogins = 0;
        }
    }

    /** BR3: a successful login resets the count of failed attempts. */
    public void registerSuccessfulLogin() {
        failedLogins = 0;
        lockedUntil = null;
    }
}