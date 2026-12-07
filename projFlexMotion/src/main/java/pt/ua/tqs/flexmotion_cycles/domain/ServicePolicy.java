package pt.ua.tqs.flexmotion_cycles.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Rules of use set by the client manager (BR18). Rows are only added, never changed: the policy
 * in force at an instant is the latest one valid from that instant or before.
 */
@Entity
@Table(name = "service_policies")
public class ServicePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private int maxTripMinutes;

    @Column(nullable = false)
    private Instant validFrom;

    protected ServicePolicy() {
        // Required by JPA.
    }

    public ServicePolicy(int maxTripMinutes, Instant validFrom) {
        this.maxTripMinutes = maxTripMinutes;
        this.validFrom = validFrom;
    }

    public Long getId() {
        return id;
    }

    public int getMaxTripMinutes() {
        return maxTripMinutes;
    }

    public Instant getValidFrom() {
        return validFrom;
    }
}
