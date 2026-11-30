package pt.ua.tqs.flexmotion_cycles.domain;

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
import java.time.Duration;
import java.time.Instant;

@Entity
@Table(name = "maintenance_tickets")
public class MaintenanceTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vehicle_id", nullable = false)
    private Vehicle vehicle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status;

    @Column(nullable = false)
    private Instant openedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketOrigin origin;

    private String faultCode;

    @Column(nullable = false)
    private Instant deadline;

    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id")
    private Trip trip;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "technician_id")
    private User technician;

    private Instant closedAt;

    protected MaintenanceTicket() {
        // Required by JPA.
    }

    /** A new ticket starts OPEN. */
    public MaintenanceTicket(Vehicle vehicle, TicketOrigin origin, Instant openedAt,
            Duration sla) {
        this.vehicle = vehicle;
        this.origin = origin;
        this.openedAt = openedAt;
        this.deadline = openedAt.plus(sla);
        this.status = TicketStatus.OPEN;
    }

    public static MaintenanceTicket forFaultEvent(Vehicle vehicle, String faultCode,
            Instant openedAt, Duration sla) {
        MaintenanceTicket ticket = new MaintenanceTicket(vehicle, TicketOrigin.FAULT_EVENT,
                openedAt, sla);
        ticket.faultCode = faultCode;
        return ticket;
    }

    public static MaintenanceTicket forDamageReport(Trip trip, String description,
            Instant openedAt, Duration sla) {
        MaintenanceTicket ticket = new MaintenanceTicket(trip.getVehicle(),
                TicketOrigin.USER_REPORT, openedAt, sla);
        ticket.trip = trip;
        ticket.description = description;
        return ticket;
    }

    public static MaintenanceTicket forStaff(Vehicle vehicle, String description,
            Instant openedAt, Duration sla) {
        MaintenanceTicket ticket = new MaintenanceTicket(vehicle, TicketOrigin.STAFF,
                openedAt, sla);
        ticket.description = description;
        return ticket;
    }

    public void assignTo(User technician) {
        if (status == TicketStatus.CLOSED) {
            throw new IllegalStateException("Ticket " + id + " is already closed");
        }
        this.technician = technician;
    }

    public void close(Instant closedAt) {
        if (status == TicketStatus.CLOSED) {
            throw new IllegalStateException("Ticket " + id + " is already closed");
        }
        this.status = TicketStatus.CLOSED;
        this.closedAt = closedAt;
    }

    public Long getId() {
        return id;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public TicketOrigin getOrigin() {
        return origin;
    }

    public String getFaultCode() {
        return faultCode;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public String getDescription() {
        return description;
    }

    public Trip getTrip() {
        return trip;
    }

    public User getTechnician() {
        return technician;
    }

    public Instant getClosedAt() {
        return closedAt;
    }
}
