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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.ColumnDefault;

/** Prototype: only what FM-27 needs to request an unlock and start a trip. */
@Entity
@Table(name = "trips")
public class Trip {

    private static final int MONEY_PRECISION = 10;
    private static final int MONEY_SCALE = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Authenticated username until the User entity exists (US-01). */
    @Column(nullable = false)
    private String username;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "start_station_id", nullable = false)
    private Station startStation;

    /** Reservation this trip fulfils (BR6); null for an immediate use. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reservation_id", unique = true)
    private Reservation reservation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TripStatus status;

    @Column(nullable = false)
    private Instant requestedAt;

    /** Time the lock opened (BR7); null until then. */
    private Instant startedAt;

    private Instant endedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "end_station_id")
    private Station endStation;

    /** BR18: maximum trip duration in force when the lock opened; null for older trips. */
    private Integer maxTripMinutes;

    /** BR11: the trip ended in the overflow zone of a full station; false for older trips. */
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean endedInOverflow;

    // Cost breakdown (BR6, BR7, BR17), stored per column; all null until the trip ends.
    @Column(precision = MONEY_PRECISION, scale = MONEY_SCALE)
    private BigDecimal unlockFee;

    private Long billedMinutes;

    private Long overtimeMinutes;

    @Column(precision = MONEY_PRECISION, scale = MONEY_SCALE)
    private BigDecimal usageCost;

    @Column(precision = MONEY_PRECISION, scale = MONEY_SCALE)
    private BigDecimal overtimeCost;

    @Column(precision = MONEY_PRECISION, scale = MONEY_SCALE)
    private BigDecimal reservationFee;

    @Column(precision = MONEY_PRECISION, scale = MONEY_SCALE)
    private BigDecimal totalCost;

    protected Trip() {
        // Required by JPA.
    }

    /** Unlock requested at the vehicle's current station; the trip has not started yet. */
    public Trip(String username, Vehicle vehicle, Instant requestedAt) {
        this(username, vehicle, requestedAt, null);
    }

    /** Unlock requested for a reserved vehicle (or without one when {@code reservation} is null). */
    public Trip(String username, Vehicle vehicle, Instant requestedAt, Reservation reservation) {
        this.username = username;
        this.vehicle = vehicle;
        this.startStation = vehicle.getStation();
        this.requestedAt = requestedAt;
        this.reservation = reservation;
        this.status = TripStatus.UNLOCK_REQUESTED;
    }

    /**
     * The lock opened: trip time counts from here (BR7), under the maximum trip duration in
     * force, which the trip keeps (BR18).
     */
    public void start(Instant startedAt, int maxTripMinutes) {
        if (status != TripStatus.UNLOCK_REQUESTED) {
            throw new IllegalStateException("Trip " + id + " is " + status + ", not UNLOCK_REQUESTED");
        }
        this.status = TripStatus.ACTIVE;
        this.startedAt = startedAt;
        this.maxTripMinutes = maxTripMinutes;
    }

    public void end(Instant endedAt, Station endStation, TripCost cost) {
        Objects.requireNonNull(endedAt, "endedAt");
        Objects.requireNonNull(endStation, "endStation");
        Objects.requireNonNull(cost, "cost");
        if (status != TripStatus.ACTIVE) {
            throw new IllegalStateException("Trip " + id + " is " + status + ", not ACTIVE");
        }
        if (endedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("Trip " + id + " cannot end before it started");
        }
        this.status = TripStatus.ENDED;
        this.endedAt = endedAt;
        this.endStation = endStation;
        this.unlockFee = cost.unlockFee();
        this.billedMinutes = cost.billedMinutes();
        this.overtimeMinutes = cost.overtimeMinutes();
        this.usageCost = cost.usageCost();
        this.overtimeCost = cost.overtimeCost();
        this.reservationFee = cost.reservationFee();
        this.totalCost = cost.total();
    }

    /** BR11: the trip ended in the overflow zone of the given full station, paying only its use. */
    public void endInOverflow(Instant endedAt, Station station, TripCost cost) {
        end(endedAt, station, cost);
        this.endedInOverflow = true;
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

    public Station getStartStation() {
        return startStation;
    }

    public Reservation getReservation() {
        return reservation;
    }

    public TripStatus getStatus() {
        return status;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }


    public Instant getEndedAt() {
        return endedAt;
    }

    public Station getEndStation() {
        return endStation;
    }

    public Integer getMaxTripMinutes() {
        return maxTripMinutes;
    }

    public boolean isEndedInOverflow() {
        return endedInOverflow;
    }

    public TripCost getCost() {
        if (status != TripStatus.ENDED) {
            return null;
        }
        return new TripCost(unlockFee, billedMinutes, overtimeMinutes, usageCost, overtimeCost, reservationFee, totalCost);
    }

    /** BR6: the fee of the reservation this trip fulfils; zero for an immediate use. */
    public BigDecimal reservationFeeDue() {
        return reservation == null ? BigDecimal.ZERO : reservation.getFee();
    }
}
