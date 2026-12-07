package pt.ua.tqs.flexmotion_cycles.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.test.web.servlet.MockMvc;

import pt.ua.tqs.flexmotion_cycles.adapters.telemetry.FakeTelemetryAdapter;
import pt.ua.tqs.flexmotion_cycles.data.BatterySwapTaskRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.TaskStatus;
import pt.ua.tqs.flexmotion_cycles.domain.TelemetryReading;

/** Steps of the battery-swap task scenarios (US-22, BR15). */
public class BatterySwapTaskSteps {

    /** Somewhere on the road between stations; an open lock is never docked. */
    private static final GeoPoint ON_THE_ROAD = new GeoPoint(40.6420, -8.6500);

    private final FakeTelemetryAdapter telemetry;
    private final BatterySwapTaskRepository batterySwapTaskRepository;
    private final MockMvc mockMvc;

    public BatterySwapTaskSteps(FakeTelemetryAdapter telemetry,
            BatterySwapTaskRepository batterySwapTaskRepository, MockMvc mockMvc) {
        this.telemetry = telemetry;
        this.batterySwapTaskRepository = batterySwapTaskRepository;
        this.mockMvc = mockMvc;
    }

    @When("the telemetry reports {string} in use with battery {int}% at {string}")
    public void reportsInUseWithBattery(String code, int battery, String readAt) {
        telemetry.reportReading(new TelemetryReading(code, Instant.parse(readAt), battery,
                ON_THE_ROAD, false, null));
    }

    @When("{string} records the battery swap of {string}")
    public void recordsTheBatterySwap(String operator, String code) throws Exception {
        mockMvc.perform(post("/api/vehicles/{code}/battery-swap", code)
                        .with(user(operator).roles(Role.OPERATOR.name())))
                .andExpect(status().isOk());
    }

    @Then("{string} has {int} open battery-swap task(s)")
    public void hasOpenBatterySwapTasks(String code, int expected) {
        assertThat(batterySwapTaskRepository.countByVehicleCodeAndStatus(code, TaskStatus.OPEN))
                .isEqualTo(expected);
    }
}
