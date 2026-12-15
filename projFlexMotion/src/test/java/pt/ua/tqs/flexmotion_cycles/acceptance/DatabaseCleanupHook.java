package pt.ua.tqs.flexmotion_cycles.acceptance;

import io.cucumber.java.Before;
import pt.ua.tqs.flexmotion_cycles.adapters.notification.FakeNotificationAdapter;
import pt.ua.tqs.flexmotion_cycles.adapters.payment.FakePaymentAdapter;
import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.MetricsSampleRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentMethodRepository;
import pt.ua.tqs.flexmotion_cycles.data.PaymentRepository;
import pt.ua.tqs.flexmotion_cycles.data.ReservationRepository;
import pt.ua.tqs.flexmotion_cycles.data.ServicePolicyRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.data.TripRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalMetricsRecorder;

/**
 * Clears the shared database before every scenario, children before parents (foreign keys),
 * empties the fake mailbox and gives the scenario the system clock back. Accounts are removed
 * too, so each scenario creates the ones it needs (US-01).
 */
public class DatabaseCleanupHook {

    private final PaymentRepository paymentRepository;
    private final AccessibleBookingRepository accessibleBookingRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final TripRepository tripRepository;
    private final ReservationRepository reservationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final UserRepository userRepository;
    private final ServicePolicyRepository servicePolicyRepository;
    private final SupportNeedRepository supportNeedRepository;
    private final FakeTelemetryAdapter telemetry;
    private final FakePaymentAdapter payments;
    private final FakeNotificationAdapter notifications;
    private final MetricsSampleRepository metricsSampleRepository;
    private final TechnicalMetricsRecorder metricsRecorder;
    private final MutableClock clock;

    public DatabaseCleanupHook(PaymentRepository paymentRepository,
            AccessibleBookingRepository accessibleBookingRepository,
            PaymentMethodRepository paymentMethodRepository, TripRepository tripRepository,
            ReservationRepository reservationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            BatterySwapTaskRepository batterySwapTaskRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            UserRepository userRepository, ServicePolicyRepository servicePolicyRepository,
            SupportNeedRepository supportNeedRepository, FakeTelemetryAdapter telemetry,
            FakePaymentAdapter payments, FakeNotificationAdapter notifications,
            MetricsSampleRepository metricsSampleRepository,
            TechnicalMetricsRecorder metricsRecorder, MutableClock clock) {
        this.paymentRepository = paymentRepository;
        this.accessibleBookingRepository = accessibleBookingRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.tripRepository = tripRepository;
        this.reservationRepository = reservationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.userRepository = userRepository;
        this.servicePolicyRepository = servicePolicyRepository;
        this.supportNeedRepository = supportNeedRepository;
        this.telemetry = telemetry;
        this.payments = payments;
        this.notifications = notifications;
        this.metricsSampleRepository = metricsSampleRepository;
        this.metricsRecorder = metricsRecorder;
        this.clock = clock;
    }

    @Before
    public void cleanDatabase() {
        paymentRepository.deleteAll();
        // After the payments that reference them, before their vehicles and stations.
        accessibleBookingRepository.deleteAll();
        // After the bookings that name them.
        supportNeedRepository.deleteAll();
        paymentMethodRepository.deleteAll();
        maintenanceTicketRepository.deleteAll();
        batterySwapTaskRepository.deleteAll();
        tripRepository.deleteAll();
        reservationRepository.deleteAll();
        vehicleRepository.deleteAll();
        stationRepository.deleteAll();
        userRepository.deleteAll();
        servicePolicyRepository.deleteAll();
        telemetry.reset();
        payments.reset();
        notifications.reset();
        metricsRecorder.saveSample();
        metricsSampleRepository.deleteAll();
        clock.reset();
    }
}
