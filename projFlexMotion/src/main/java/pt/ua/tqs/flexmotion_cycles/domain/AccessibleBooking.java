package pt.ua.tqs.flexmotion_cycles.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Books an accessible vehicle for a time window, from its pick-up hub to a return hub, for a
 * fixed price (BR20). Bookings of the same vehicle must not overlap (BR21). It names the
 * passenger and at least one support need (BR19), seen only by the hubs' technicians.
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

    @Column(nullable = false, length = Passenger.NAME_MAX_LENGTH)
    private String passengerName;

    @Column(nullable = false)
    private boolean usesWheelchair;

    @Column(length = Passenger.NOTES_MAX_LENGTH)
    private String notes;

    /** At least one of them gives access to the vehicle's type (BR19). */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "accessible_booking_support_needs",
            joinColumns = @JoinColumn(name = "accessible_booking_id"),
            inverseJoinColumns = @JoinColumn(name = "support_need_id"))
    private Set<SupportNeed> supportNeeds = new HashSet<>();

    /** Code of the vehicle the booking had before its last move (BR23); null if never moved. */
    private String reallocatedFrom;

    /** When the booking was last moved or cancelled because its vehicle became unavailable. */
    private Instant reallocatedAt;

    /** When the hub technician recorded the start (US-18); null until then. */
    private Instant startedAt;

    /** Actual return time, as the hub technician recorded it (US-18); null until then. */
    private Instant returnedAt;

    @Enumerated(EnumType.STRING)
    private ReturnCondition returnCondition;

    /** Optimistic locking: the booking and later hub operations cannot both change it. */
    @Version
    private Long version;

    protected AccessibleBooking() {
        // Required by JPA.
    }

    /** A new booking is CONFIRMED once its price has been paid. */
    public AccessibleBooking(String username, Vehicle vehicle, Station pickupStation,
            Station returnStation, Instant startsAt, Instant endsAt, BigDecimal price,
            Instant createdAt, Passenger passenger) {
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
        Objects.requireNonNull(passenger, "passenger");
        this.passengerName = passenger.name();
        this.usesWheelchair = passenger.usesWheelchair();
        this.notes = passenger.notes();
        this.supportNeeds.addAll(passenger.supportNeeds());
    }

    /**
     * BR21: whether this booking shares any time with the window [start, end). Windows are
     * half-open, so a booking ending at 12:00 does not overlap one starting at 12:00.
     */
    public boolean overlaps(Instant start, Instant end) {
        return startsAt.isBefore(end) && start.isBefore(endsAt);
    }

    /** Whether the account is a technician of the pick-up or the return hub (US-17). */
    public boolean isStaffedBy(String email) {
        return pickupStation.isStaffedBy(email) || returnStation.isStaffedBy(email);
    }

    /**
     * BR23: its vehicle became unavailable, so the booking keeps its window, hubs and price on
     * another vehicle. A vehicle of another type is never chosen.
     */
    public void moveTo(Vehicle replacement, Instant at) {
        requireConfirmed();
        if (replacement.getType() != vehicle.getType()) {
            throw new IllegalArgumentException("Booking " + id + " needs a " + vehicle.getType()
                    + ", not a " + replacement.getType());
        }
        reallocatedFrom = vehicle.getCode();
        reallocatedAt = Objects.requireNonNull(at, "at");
        vehicle = replacement;
    }

    /** BR23: CONFIRMED → CANCELLED, when no vehicle can replace its unavailable one. */
    public void cancel(Instant at) {
        requireConfirmed();
        reallocatedAt = Objects.requireNonNull(at, "at");
        status = BookingStatus.CANCELLED;
    }

    /** US-18: CONFIRMED → IN_PROGRESS, when the hub technician hands the vehicle over. */
    public void start(Instant at) {
        requireStatus(BookingStatus.CONFIRMED);
        startedAt = Objects.requireNonNull(at, "at");
        status = BookingStatus.IN_PROGRESS;
    }

    /**
     * US-18: IN_PROGRESS → COMPLETED, with the actual return time, even if it is late, and the
     * condition the technician found the vehicle in.
     */
    public void complete(Instant at, ReturnCondition condition) {
        requireStatus(BookingStatus.IN_PROGRESS);
        Objects.requireNonNull(at, "at");
        if (at.isBefore(startedAt)) {
            throw new IllegalArgumentException("Booking " + id + " cannot end before its start");
        }
        returnCondition = Objects.requireNonNull(condition, "condition");
        returnedAt = at;
        status = BookingStatus.COMPLETED;
    }

    /**
     * CONFIRMED → NO_SHOW, when the passenger has not arrived. The booking no longer holds
     * its vehicle and its fixed price stays paid.
     */
    public void markNoShow() {
        requireConfirmed();
        status = BookingStatus.NO_SHOW;
    }

    /** Returned after the end of its window; a return at the end itself is on time. */
    public boolean isLate() {
        return returnedAt != null && returnedAt.isAfter(endsAt);
    }

    private void requireConfirmed() {
        requireStatus(BookingStatus.CONFIRMED);
    }

    private void requireStatus(BookingStatus expected) {
        if (status != expected) {
            throw new IllegalStateException(
                    "Booking " + id + " is " + status + ", not " + expected);
        }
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

    public String getPassengerName() {
        return passengerName;
    }

    public boolean usesWheelchair() {
        return usesWheelchair;
    }

    public String getNotes() {
        return notes;
    }

    public Set<SupportNeed> getSupportNeeds() {
        return Collections.unmodifiableSet(supportNeeds);
    }

    public String getReallocatedFrom() {
        return reallocatedFrom;
    }

    public Instant getReallocatedAt() {
        return reallocatedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getReturnedAt() {
        return returnedAt;
    }

    public ReturnCondition getReturnCondition() {
        return returnCondition;
    }
}
