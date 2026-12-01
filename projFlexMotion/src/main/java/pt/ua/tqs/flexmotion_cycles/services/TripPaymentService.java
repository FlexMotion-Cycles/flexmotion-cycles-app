package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;

import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentStatus;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentPort;
import pt.ua.tqs.flexmotion_cycles.ports.PaymentResult;

/** Payment of a finished trip (BR8) and the end of its deposit hold (BR16). */
@Service
public class TripPaymentService {

    private final PaymentRepository paymentRepository;
    private final DepositService depositService;
    private final PaymentPort paymentPort;
    private final GatewayCompensation compensation;

    public TripPaymentService(PaymentRepository paymentRepository, DepositService depositService,
            PaymentPort paymentPort, GatewayCompensation compensation) {
        this.paymentRepository = paymentRepository;
        this.depositService = depositService;
        this.paymentPort = paymentPort;
        this.compensation = compensation;
    }

    /**
     * BR8: charges the total of the ended trip to the card holding its deposit. Accepted: the
     * trip is paid and the deposit released. Declined: the deposit is captured up to the total
     * and only the remainder stays pending (DECLINED) until the user settles it (BR16).
     */
    public void chargeTrip(Trip trip) {
        BigDecimal total = trip.getCost().total();
        Instant at = trip.getEndedAt();
        Optional<Payment> deposit = paymentRepository
                .findByTripAndType(trip, PaymentType.DEPOSIT)
                .filter(payment -> payment.getStatus() == PaymentStatus.AUTHORIZED);
        PaymentMethod card = deposit.map(Payment::getPaymentMethod)
                .orElseGet(() -> depositService.requireDefaultCard(trip.getUsername()));

        PaymentResult charge = paymentPort.charge(card.getGatewayToken(), total);
        if (charge.approved()) {
            Payment payment = new Payment(PaymentType.TRIP, total, card, trip, at);
            payment.markCaptured(charge.gatewayRef());
            compensation.refundIfRolledBack(charge.gatewayRef(), total);
            paymentRepository.save(payment);
            deposit.ifPresent(this::release);
            return;
        }
        BigDecimal covered = deposit.map(held -> capture(held, total)).orElse(BigDecimal.ZERO);
        BigDecimal remainder = total.subtract(covered);
        if (remainder.signum() > 0) {
            Payment pending = new Payment(PaymentType.TRIP, remainder, card, trip, at);
            pending.markDeclined();
            paymentRepository.save(pending);
        }
    }

    private void release(Payment deposit) {
        if (paymentPort.release(deposit.getGatewayRef()).approved()) {
            deposit.markReleased();
        }
    }

    /** Captures the deposit up to the amount due; returns what it covered, zero if declined. */
    private BigDecimal capture(Payment deposit, BigDecimal due) {
        BigDecimal covered = due.min(deposit.getAmount());
        PaymentResult result = paymentPort.capture(deposit.getGatewayRef(), covered);
        if (!result.approved()) {
            return BigDecimal.ZERO;
        }
        deposit.markCaptured(result.gatewayRef(), covered);
        compensation.refundIfRolledBack(result.gatewayRef(), covered);
        return covered;
    }
}
