package pt.ua.tqs.flexmotion_cycles.domain;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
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
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A place where vehicles are docked. Conventional stations have an overflow zone (BR11);
 * accessible hubs have step-free access information and technician hours.
 */
@Entity
@Table(name = "stations")
public class Station {

    /** Rounding error of GeoPoint distances (below 1e-9 m) must not move a boundary (BR11). */
    private static final double DISTANCE_TOLERANCE_METERS = 0.001;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @Embedded
    private GeoPoint location;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StationType type;

    @Column(nullable = false)
    private int dockCapacity;

    /** Conventional stations only; null for accessible hubs. */
    private Double overflowRadiusMeters;

    /** Accessible hubs only; null for conventional stations. */
    private Boolean stepFreeAccess;

    /** Accessible hubs only; null for conventional stations. */
    private LocalTime technicianFrom;

    /** Accessible hubs only; null for conventional stations. */
    private LocalTime technicianTo;

    /** Vehicle types set by the client manager (BR18); empty until then. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "station_allowed_types",
            joinColumns = @JoinColumn(name = "station_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false)
    private Set<VehicleType> allowedTypes = new HashSet<>();

    /** Operators who staff this accessible hub as its technicians (US-17, US-18). */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "station_technicians",
            joinColumns = @JoinColumn(name = "station_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<User> technicians = new HashSet<>();

    @Version
    private Long version;

    protected Station() {
        // Required by JPA.
    }

    /** Station without the type-specific details (used by the FM-27 trip flow and tests). */
    public Station(String name, double latitude, double longitude, int dockCapacity,
            StationType type) {
        this(name, new GeoPoint(latitude, longitude), type, dockCapacity);
    }

    private Station(String name, GeoPoint location, StationType type, int dockCapacity) {
        this.name = name;
        this.location = location;
        this.type = type;
        this.dockCapacity = dockCapacity;
    }

    /** Creates a conventional station with an overflow zone of the given radius. */
    public static Station conventional(String name, GeoPoint location, int dockCapacity,
            double overflowRadiusMeters) {
        Station station = new Station(name, location, StationType.CONVENTIONAL, dockCapacity);
        station.overflowRadiusMeters = overflowRadiusMeters;
        return station;
    }

    /** Creates an accessible hub with its step-free access flag and technician hours. */
    public static Station accessible(String name, GeoPoint location, int dockCapacity,
            boolean stepFreeAccess, LocalTime technicianFrom, LocalTime technicianTo) {
        Station station = new Station(name, location, StationType.ACCESSIBLE, dockCapacity);
        station.stepFreeAccess = stepFreeAccess;
        station.technicianFrom = technicianFrom;
        station.technicianTo = technicianTo;
        return station;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public GeoPoint getLocation() {
        return location;
    }

    public double getLatitude() {
        return location.latitude();
    }

    public double getLongitude() {
        return location.longitude();
    }

    public StationType getType() {
        return type;
    }

    public int getDockCapacity() {
        return dockCapacity;
    }

    /** Same as {@link #getDockCapacity()}; kept for the FM-27 code until both are unified. */
    public int getCapacity() {
        return dockCapacity;
    }

    public Double getOverflowRadiusMeters() {
        return overflowRadiusMeters;
    }

    /**
     * BR11: the position is inside this station's overflow zone (radius 10 m: 10.0 m in,
     * 10.1 m out). A station without an overflow zone contains no position.
     */
    public boolean isInOverflowZone(GeoPoint position) {
        return overflowRadiusMeters != null && location.distanceMetersTo(position)
                <= overflowRadiusMeters + DISTANCE_TOLERANCE_METERS;
    }

    public Boolean getStepFreeAccess() {
        return stepFreeAccess;
    }

    public LocalTime getTechnicianFrom() {
        return technicianFrom;
    }

    public LocalTime getTechnicianTo() {
        return technicianTo;
    }

    /**
     * Vehicle types allowed at this station (BR18). Until the client manager sets them, every
     * type of the station's service: accessible types at accessible hubs, the others elsewhere.
     */
    public Set<VehicleType> getAllowedTypes() {
        if (allowedTypes.isEmpty()) {
            boolean accessibleHub = type == StationType.ACCESSIBLE;
            return Collections.unmodifiableSet(Arrays.stream(VehicleType.values())
                    .filter(vehicleType -> vehicleType.isAccessible() == accessibleHub)
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(VehicleType.class))));
        }
        return Collections.unmodifiableSet(EnumSet.copyOf(allowedTypes));
    }

    public Set<User> getTechnicians() {
        return Collections.unmodifiableSet(technicians);
    }

    /** Whether the account with this email is one of this hub's technicians. */
    public boolean isStaffedBy(String email) {
        return technicians.stream().anyMatch(technician -> technician.getEmail().equals(email));
    }

    /** Adds a technician; the caller checks the rules first. Adding twice changes nothing. */
    public void addTechnician(User technician) {
        if (!isStaffedBy(technician.getEmail())) {
            technicians.add(technician);
        }
    }

    public void removeTechnician(User technician) {
        technicians.removeIf(staff -> staff.getEmail().equals(technician.getEmail()));
    }

    /** Applies the client manager's rules of use (BR18); the caller checks them first. */
    public void changeRulesOfUse(int dockCapacity, Set<VehicleType> allowedTypes) {
        this.dockCapacity = dockCapacity;
        this.allowedTypes.clear();
        this.allowedTypes.addAll(allowedTypes);
    }
}
