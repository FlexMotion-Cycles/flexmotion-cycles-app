package pt.ua.tqs.flexmotion_cycles.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Books an accessible vehicle for a time window, from its pick-up hub to a return hub, for a
 * fixed price (BR20). Bookings of the same vehicle must not overlap (BR21).
 */
@Entity
@Table(name = "accessible_bookings")
public class AccessibleBooking {

    private static final int MONEY_PRECISION = 10;
    private static final int MONEY_SCALE = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Authenticated username of the user who booked, as in {@link Reservation}. */
    @Column(nullable = false)
    private String username;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pickup_station_id", nullable = false)
    private Station pickupStation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_station_id", nullable = false)
    private Station returnStation;

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status;

    /** Price at booking time, so later price changes do not affect it (BR18, BR20). */
    @Column(nullable = false, precision = MONEY_PRECISION, scale = MONEY_SCALE)
    private BigDecimal price;

    @Column(nullable = false)
    private Instant createdAt;

    /** Optimistic locking: the booking and later hub operations cannot both change it. */
    @Version
    private Long version;

    protected AccessibleBooking() {
        // Required by JPA.
    }

    /** A new booking is CONFIRMED once its price has been paid. */
    public AccessibleBooking(String username, Vehicle vehicle, Station pickupStation,
            Station returnStation, Instant startsAt, Instant endsAt, BigDecimal price,
            Instant createdAt) {
        this.username = Objects.requireNonNull(username, "username");
        this.vehicle = Objects.requireNonNull(vehicle, "vehicle");
        this.pickupStation = Objects.requireNonNull(pickupStation, "pickupStation");
        this.returnStation = Objects.requireNonNull(returnStation, "returnStation");
        this.startsAt = Objects.requireNonNull(startsAt, "startsAt");
        this.endsAt = Objects.requireNonNull(endsAt, "endsAt");
        if (!endsAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("A booking must end after it starts");
        }
        this.price = Objects.requireNonNull(price, "price");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.status = BookingStatus.CONFIRMED;
    }

    /**
     * BR21: whether this booking shares any time with the window [start, end). Windows are
     * half-open, so a booking ending at 12:00 does not overlap one starting at 12:00.
     */
    public boolean overlaps(Instant start, Instant end) {
        return startsAt.isBefore(end) && start.isBefore(endsAt);
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public Station getPickupStation() {
        return pickupStation;
    }

    public Station getReturnStation() {
        return returnStation;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
