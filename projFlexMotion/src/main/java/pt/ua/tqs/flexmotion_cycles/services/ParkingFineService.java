package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Instant;

import org.springframework.stereotype.Service;

import pt.ua.tqs.flexmotion_cycles.config.ParkingFineProperties;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;

/** BR10: the improper parking fine, charged to the linked card of the trip. */
@Service
public class ParkingFineService {

    private final PaymentRepository paymentRepository;
    private final DepositService depositService;
    private final PaymentPort paymentPort;
    private final GatewayCompensation compensation;
    private final ParkingFineProperties properties;

    public ParkingFineService(PaymentRepository paymentRepository, DepositService depositService,
            PaymentPort paymentPort, GatewayCompensation compensation,
            ParkingFineProperties properties) {
        this.paymentRepository = paymentRepository;
        this.depositService = depositService;
        this.paymentPort = paymentPort;
        this.compensation = compensation;
        this.properties = properties;
    }

    /**
     * BR10: charges the fine plus the recovery cost of an improper parking, once per trip, to
     * the card holding the trip's deposit. Declined: it stays pending, so new trips are refused
     * until the user settles it (BR8).
     */
    public void fineImproperParking(Trip trip, Instant lockedAt) {
        if (paymentRepository.findByTripAndType(trip, PaymentType.FINE).isPresent()) {
            return;
        }
        PaymentMethod card = paymentRepository.findByTripAndType(trip, PaymentType.DEPOSIT)
                .map(Payment::getPaymentMethod)
                .orElseGet(() -> depositService.requireDefaultCard(trip.getUsername()));
        BigDecimal amount = properties.total();
        Payment fine = new Payment(PaymentType.FINE, amount, card, trip, lockedAt);
        PaymentResult charge = paymentPort.charge(card.getGatewayToken(), amount);
        if (charge.approved()) {
            fine.markCaptured(charge.gatewayRef());
            compensation.refundIfRolledBack(charge.gatewayRef(), amount);
        } else {
            fine.markDeclined();
        }
        paymentRepository.save(fine);
    }
}
