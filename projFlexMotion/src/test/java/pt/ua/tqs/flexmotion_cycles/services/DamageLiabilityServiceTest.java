package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.DamageLiabilityProperties;
import pt.ua.tqs.flexmotion_cycles.config.MaintenanceProperties;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageConfirmationNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageConfirmationRefusedException;

@ExtendWith(MockitoExtension.class)
class DamageLiabilityServiceTest {

    private static final Long TICKET_ID = 3L;
    private static final String REPORTER = "ines@valeclaro.test";
    private static final String PREVIOUS_RIDER = "rui@valeclaro.test";
    private static final String TECHNICIAN = "bruno@valeclaro.test";
    private static final String RUI_CARD_TOKEN = "tok_rui";
    private static final Instant PREVIOUS_START = Instant.parse("2026-11-30T09:00:00Z");
    private static final Instant PREVIOUS_END = Instant.parse("2026-11-30T09:20:00Z");
    private static final Instant REPORTING_START = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-30T15:00:00Z");
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);
    private static final Duration ONE_SECOND = Duration.ofSeconds(1);
    private static final Duration SLA = Duration.ofHours(48);
    private static final Duration SLA_ALERT_LEAD = Duration.ofHours(8);
    private static final int MAX_TRIP_MINUTES = 90;
    private static final BigDecimal REPAIR_COST = new BigDecimal("40.00");
    private static final BigDecimal RECOVERY_FEE = new BigDecimal("10.00");
    private static final BigDecimal DAMAGE_TOTAL = new BigDecimal("50.00");
    private static final BigDecimal DEPOSIT = new BigDecimal("10.00");
    private static final TripCost COST = new TripCost(new BigDecimal("1.00"), 20, 0,
            new BigDecimal("3.00"), new BigDecimal("0.00"), new BigDecimal("0.00"),
            new BigDecimal("4.00"));

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private DepositService depositService;

    @Mock
    private PaymentPort paymentPort;

    @Mock
    private GatewayCompensation compensation;

    private final Station central =
            new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL);
    private final Vehicle vehicle = new Vehicle("EB-01", VehicleType.E_BIKE, 80, central);
    private final PaymentMethod ruiCard = new PaymentMethod(PREVIOUS_RIDER, RUI_CARD_TOKEN, "4242");
    private final User rui = new User("Rui", PREVIOUS_RIDER, "hash", LocalDate.of(1990, 1, 1));
    private final User bruno = new User("Bruno", TECHNICIAN, "hash", LocalDate.of(1988, 6, 1));
    private final Trip previousTrip = endedTrip();

    private DamageLiabilityService service;

    @BeforeEach
    void setUp() {
        service = new DamageLiabilityService(maintenanceTicketRepository, tripRepository,
                userRepository, paymentRepository, depositService, paymentPort, compensation,
                new MaintenanceProperties(SLA, FIVE_MINUTES, SLA_ALERT_LEAD),
                new DamageLiabilityProperties(RECOVERY_FEE), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @Requirement("FM-39")
    void damageReportedFiveMinutesAfterTheStartIsChargedToThePreviousRiderWhoIsBanned() {
        MaintenanceTicket ticket = reportedAt(REPORTING_START.plus(FIVE_MINUTES));
        previousRiderFound();
        when(paymentPort.charge(RUI_CARD_TOKEN, DAMAGE_TOTAL))
                .thenReturn(PaymentResult.approved("ch_damage"));

        service.confirmDamage(TECHNICIAN, TICKET_ID, REPAIR_COST);

        assertThat(ticket.getLiableUser()).isSameAs(rui);
        assertThat(ticket.getRepairCost()).isEqualByComparingTo(REPAIR_COST);
        assertThat(rui.isBanned()).isTrue();
        Payment payment = savedPayment();
        assertThat(payment.getType()).isEqualTo(PaymentType.DAMAGE);
        assertThat(payment.getAmount()).isEqualByComparingTo(DAMAGE_TOTAL);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getTrip()).isSameAs(previousTrip);
        verify(compensation).refundIfRolledBack("ch_damage", DAMAGE_TOTAL);
    }

    @Test
    @Requirement("FM-39")
    void declinedDamageChargeStaysPendingAndTheAccountIsStillBanned() {
        reportedAt(REPORTING_START);
        previousRiderFound();
        when(paymentPort.charge(RUI_CARD_TOKEN, DAMAGE_TOTAL))
                .thenReturn(PaymentResult.declined());

        service.confirmDamage(TECHNICIAN, TICKET_ID, REPAIR_COST);

        assertThat(savedPayment().getStatus()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(rui.isBanned()).isTrue();
    }

    @Test
    @Requirement("FM-39")
    void damageReportedFiveMinutesAndOneSecondAfterTheStartIsRefused() {
        reportedAt(REPORTING_START.plus(FIVE_MINUTES).plus(ONE_SECOND));

        assertRefused();
    }

    @Test
    @Requirement("FM-39")
    void staffTicketIsRefused() {
        MaintenanceTicket staffTicket = MaintenanceTicket.forStaff(vehicle, "Loose saddle",
                REPORTING_START, SLA);
        staffTicket.assignTo(bruno);
        when(maintenanceTicketRepository.findWithVehicleAndTechnicianById(TICKET_ID))
                .thenReturn(Optional.of(staffTicket));

        assertRefused();
    }

    @Test
    @Requirement("FM-39")
    void refusedWhenNoTripEndedOnTheVehicleBefore() {
        reportedAt(REPORTING_START);
        when(tripRepository.findFirstByVehicleAndStatusAndEndedAtBeforeOrderByEndedAtDesc(
                vehicle, TripStatus.ENDED, REPORTING_START)).thenReturn(Optional.empty());

        assertRefused();
    }

    @Test
    @Requirement("FM-39")
    void refusedWhenThePreviousRiderReportedDamageOnTheirTrip() {
        reportedAt(REPORTING_START);
        previousTripFound();
        when(maintenanceTicketRepository.existsByTripAndOrigin(previousTrip,
                TicketOrigin.USER_REPORT)).thenReturn(true);

        assertRefused();
    }

    @Test
    @Requirement("FM-39")
    void damageCannotBeConfirmedTwice() {
        reportedAt(REPORTING_START).confirmDamage(rui, REPAIR_COST);

        assertThatThrownBy(() -> service.confirmDamage(TECHNICIAN, TICKET_ID, REPAIR_COST))
                .isInstanceOf(DamageConfirmationRefusedException.class);
        verify(paymentPort, never()).charge(any(), any());
    }

    @Test
    @Requirement("FM-39")
    void onlyTheAssignedTechnicianConfirmsTheDamage() {
        reportedAt(REPORTING_START);

        assertThatThrownBy(() -> service.confirmDamage("carla@valeclaro.test", TICKET_ID,
                REPAIR_COST)).isInstanceOf(DamageConfirmationNotAllowedException.class);
        assertThat(rui.isBanned()).isFalse();
        verify(paymentPort, never()).charge(any(), any());
    }

    private void assertRefused() {
        assertThatThrownBy(() -> service.confirmDamage(TECHNICIAN, TICKET_ID, REPAIR_COST))
                .isInstanceOf(DamageConfirmationRefusedException.class);
        assertThat(rui.isBanned()).isFalse();
        verify(paymentPort, never()).charge(any(), any());
    }

    private MaintenanceTicket reportedAt(Instant openedAt) {
        Trip reportingTrip = new Trip(REPORTER, vehicle, REPORTING_START);
        reportingTrip.start(REPORTING_START, MAX_TRIP_MINUTES);
        MaintenanceTicket ticket = MaintenanceTicket.forDamageReport(reportingTrip,
                "Broken mudguard", openedAt, SLA);
        ticket.assignTo(bruno);
        when(maintenanceTicketRepository.findWithVehicleAndTechnicianById(TICKET_ID))
                .thenReturn(Optional.of(ticket));
        return ticket;
    }

    private void previousTripFound() {
        when(tripRepository.findFirstByVehicleAndStatusAndEndedAtBeforeOrderByEndedAtDesc(
                vehicle, TripStatus.ENDED, REPORTING_START)).thenReturn(Optional.of(previousTrip));
    }

    private void previousRiderFound() {
        previousTripFound();
        when(userRepository.findByEmail(PREVIOUS_RIDER)).thenReturn(Optional.of(rui));
        when(paymentRepository.findByTripAndType(previousTrip, PaymentType.DEPOSIT))
                .thenReturn(Optional.of(new Payment(PaymentType.DEPOSIT, DEPOSIT, ruiCard,
                        previousTrip, PREVIOUS_START)));
    }

    private Payment savedPayment() {
        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        return captor.getValue();
    }

    private Trip endedTrip() {
        Trip trip = new Trip(PREVIOUS_RIDER, vehicle, PREVIOUS_START);
        trip.start(PREVIOUS_START, MAX_TRIP_MINUTES);
        trip.end(PREVIOUS_END, central, COST);
        return trip;
    }
}
