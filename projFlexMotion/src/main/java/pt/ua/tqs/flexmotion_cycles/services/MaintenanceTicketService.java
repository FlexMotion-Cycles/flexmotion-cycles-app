package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleLifecycle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageReportRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaintenanceTicketNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TechnicianNotEligibleException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TicketCloseNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TripNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

@Service
public class MaintenanceTicketService {

    private final TripRepository tripRepository;
    private final VehicleRepository vehicleRepository;
    private final UserRepository userRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final MaintenanceProperties maintenanceProperties;
    private final Clock clock;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final VehicleUnavailability unavailability;
    private final VehicleLifecycle lifecycle = new VehicleLifecycle();

    public MaintenanceTicketService(TripRepository tripRepository,
            VehicleRepository vehicleRepository, UserRepository userRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            MaintenanceProperties maintenanceProperties, Clock clock,
            BatterySwapTaskRepository batterySwapTaskRepository,
            VehicleUnavailability unavailability) {
        this.tripRepository = tripRepository;
        this.vehicleRepository = vehicleRepository;
        this.userRepository = userRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.maintenanceProperties = maintenanceProperties;
        this.clock = clock;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.unavailability = unavailability;
    }

    @Transactional
    public MaintenanceTicket reportDamage(String username, Long tripId, String description) {
        Trip trip = tripRepository.findByIdAndUsername(tripId, username)
                .orElseThrow(() -> new TripNotFoundException(tripId));
        Instant now = clock.instant();
        if (!withinReportWindow(trip.getStartedAt(), now)
                && !withinReportWindow(trip.getEndedAt(), now)) {
            throw new DamageReportRefusedException(tripId);
        }
        MaintenanceTicket ticket = maintenanceTicketRepository.save(
                MaintenanceTicket.forDamageReport(trip, description, now,
                        maintenanceProperties.ticketSla()));
        unavailability.moveToMaintenance(trip.getVehicle());
        return ticket;
    }

    @Transactional
    public MaintenanceTicket openByStaff(String vehicleCode, String description) {
        Vehicle vehicle = vehicleRepository.findByCode(vehicleCode)
                .orElseThrow(() -> new VehicleNotFoundException(vehicleCode));
        MaintenanceTicket ticket = maintenanceTicketRepository.save(
                MaintenanceTicket.forStaff(vehicle, description, clock.instant(),
                        maintenanceProperties.ticketSla()));
        unavailability.moveToMaintenance(vehicle);
        return ticket;
    }

    /** The open tickets, the one due first at the top (US-20). */
    @Transactional(readOnly = true)
    public List<MaintenanceTicket> openTickets() {
        return maintenanceTicketRepository.findByStatusOrderByDeadlineAscIdAsc(TicketStatus.OPEN);
    }

    /** The operators a ticket can be assigned to, by name. */
    @Transactional(readOnly = true)
    public List<User> technicians() {
        return userRepository.findByRoleOrderByNameAscEmailAsc(Role.OPERATOR);
    }

    @Transactional
    public MaintenanceTicket assignTechnician(Long ticketId, Long technicianId) {
        MaintenanceTicket ticket = findTicket(ticketId);
        User technician = userRepository.findById(technicianId)
                .orElseThrow(() -> new UserNotFoundException(technicianId));
        if (technician.getRole() != Role.OPERATOR) {
            throw new TechnicianNotEligibleException(technicianId);
        }
        ticket.assignTo(technician);
        return ticket;
    }

    @Transactional
    public MaintenanceTicket close(String technicianEmail, Long ticketId) {
        MaintenanceTicket ticket = findTicket(ticketId);
        User technician = ticket.getTechnician();
        if (technician == null || !technician.getEmail().equals(technicianEmail)) {
            throw new TicketCloseNotAllowedException(ticketId);
        }
        ticket.close(clock.instant());
        Vehicle vehicle = ticket.getVehicle();
        // BR15: a vehicle waiting for a battery swap stays in maintenance until it is recorded.
        if (vehicle.getState() == VehicleState.MAINTENANCE
                && !batterySwapTaskRepository.existsByVehicleAndStatus(vehicle, TaskStatus.OPEN)) {
            lifecycle.apply(vehicle, VehicleState.AVAILABLE);
        }
        return ticket;
    }

    private MaintenanceTicket findTicket(Long ticketId) {
        return maintenanceTicketRepository.findWithVehicleAndTechnicianById(ticketId)
                .orElseThrow(() -> new MaintenanceTicketNotFoundException(ticketId));
    }

    private boolean withinReportWindow(Instant from, Instant now) {
        return from != null && !now.isBefore(from)
                && !now.isAfter(from.plus(maintenanceProperties.damageReportWindow()));
    }
}