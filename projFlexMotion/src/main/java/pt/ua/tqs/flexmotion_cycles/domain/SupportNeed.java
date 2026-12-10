package pt.ua.tqs.flexmotion_cycles.domain;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;

/**
 * A support need accepted by the accessible service, such as help with the transfer from a
 * wheelchair, and the accessible vehicle types it gives access to (US-17, BR19). The client
 * manager defines them; the rules on the types are checked by the service.
 */
@Entity
@Table(name = "support_needs")
public class SupportNeed {

    /** Longest name of a support need. */
    public static final int NAME_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = NAME_MAX_LENGTH)
    private String name;

    // Red: not persisted yet.
    @Transient
    private Set<VehicleType> eligibleTypes = new HashSet<>();

    /** Optimistic locking: two concurrent changes by the client manager cannot both win. */
    @Version
    private Long version;

    protected SupportNeed() {
        // Required by JPA.
    }

    public SupportNeed(String name, Set<VehicleType> eligibleTypes) {
        this.name = Objects.requireNonNull(name, "name");
    }

    /** Whether this need gives access to vehicles of the given type. */
    public boolean isEligibleFor(VehicleType type) {
        return false;
    }

    /** Replaces the types this need gives access to; the caller checks them first. */
    public void changeEligibleTypes(Set<VehicleType> types) {
        // Red: not implemented yet.
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Set<VehicleType> getEligibleTypes() {
        return eligibleTypes;
    }
}
