package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.ua.tqs.flexmotion_cycles.config.DamageLiabilityProperties;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageConfirmationNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageConfirmationRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaintenanceTicketNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

@Service
public class DamageLiabilityService {

    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final DepositService depositService;
    private final PaymentPort paymentPort;
    private final GatewayCompensation compensation;
    private final MaintenanceProperties maintenanceProperties;
    private final DamageLiabilityProperties damageLiabilityProperties;
    private final Clock clock;

    public DamageLiabilityService(MaintenanceTicketRepository maintenanceTicketRepository,
            TripRepository tripRepository, UserRepository userRepository,
            PaymentRepository paymentRepository, DepositService depositService,
            PaymentPort paymentPort, GatewayCompensation compensation,
            MaintenanceProperties maintenanceProperties,
            DamageLiabilityProperties damageLiabilityProperties, Clock clock) {
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.tripRepository = tripRepository;
        this.userRepository = userRepository;
        this.paymentRepository = paymentRepository;
        this.depositService = depositService;
        this.paymentPort = paymentPort;
        this.compensation = compensation;
        this.maintenanceProperties = maintenanceProperties;
        this.damageLiabilityProperties = damageLiabilityProperties;
        this.clock = clock;
    }

    @Transactional
    public MaintenanceTicket confirmDamage(String technicianEmail, Long ticketId,
            BigDecimal repairCost) {
        MaintenanceTicket ticket = maintenanceTicketRepository
                .findWithVehicleAndTechnicianById(ticketId)
                .orElseThrow(() -> new MaintenanceTicketNotFoundException(ticketId));
        User technician = ticket.getTechnician();
        if (technician == null || !technician.getEmail().equals(technicianEmail)) {
            throw new DamageConfirmationNotAllowedException(ticketId);
        }
        if (ticket.isDamageConfirmed() || !reportedAtTripStart(ticket)) {
            throw new DamageConfirmationRefusedException(ticketId);
        }
        Trip previousTrip = tripRepository
                .findFirstByVehicleAndStatusAndEndedAtBeforeOrderByEndedAtDesc(
                        ticket.getVehicle(), TripStatus.ENDED, ticket.getTrip().getStartedAt())
                .filter(trip -> !maintenanceTicketRepository.existsByTripAndOrigin(trip,
                        TicketOrigin.USER_REPORT))
                .orElseThrow(() -> new DamageConfirmationRefusedException(ticketId));
        User liableUser = userRepository.findByEmail(previousTrip.getUsername())
                .orElseThrow(() -> new UserNotFoundException(previousTrip.getUsername()));
        ticket.confirmDamage(liableUser, repairCost);
        liableUser.ban();
        chargeDamage(previousTrip, repairCost.add(damageLiabilityProperties.recoveryFee()));
        return ticket;
    }

    private boolean reportedAtTripStart(MaintenanceTicket ticket) {
        if (ticket.getOrigin() != TicketOrigin.USER_REPORT) {
            return false;
        }
        Instant startedAt = ticket.getTrip().getStartedAt();
        return !ticket.getOpenedAt()
                .isAfter(startedAt.plus(maintenanceProperties.damageReportWindow()));
    }

    private void chargeDamage(Trip trip, BigDecimal total) {
        PaymentMethod card = paymentRepository.findByTripAndType(trip, PaymentType.DEPOSIT)
                .map(Payment::getPaymentMethod)
                .orElseGet(() -> depositService.requireDefaultCard(trip.getUsername()));
        Payment payment = new Payment(PaymentType.DAMAGE, total, card, trip, clock.instant());
        PaymentResult result = paymentPort.charge(card.getGatewayToken(), total);
        if (result.approved()) {
            payment.markCaptured(result.gatewayRef());
            compensation.refundIfRolledBack(result.gatewayRef(), total);
        } else {
            payment.markDeclined();
        }
        paymentRepository.save(payment);
    }
}
