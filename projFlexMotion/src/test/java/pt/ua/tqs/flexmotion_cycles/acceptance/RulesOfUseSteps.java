package pt.ua.tqs.flexmotion_cycles.acceptance;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import pt.ua.tqs.flexmotion_cycles.data.ServicePolicyRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.domain.ServicePolicy;
import pt.ua.tqs.flexmotion_cycles.domain.Station;

/** Steps for US-23. Each scenario gets a new instance, so the fields never leak between them. */
public class RulesOfUseSteps {

    private static final String RULES_URL = "/api/client/rules-of-use";

    /** A policy set long before any time used by the scenarios. */
    private static final Instant BEFORE_THE_SCENARIO = Instant.parse("2026-01-01T00:00:00Z");

    private final MockMvc mockMvc;
    private final ServicePolicyRepository servicePolicyRepository;
    private final StationRepository stationRepository;
    private final MutableClock clock;

    private ResultActions response;
    private HttpStatus expectedRefusal;

    public RulesOfUseSteps(MockMvc mockMvc, ServicePolicyRepository servicePolicyRepository,
            StationRepository stationRepository, MutableClock clock) {
        this.mockMvc = mockMvc;
        this.servicePolicyRepository = servicePolicyRepository;
        this.stationRepository = stationRepository;
        this.clock = clock;
    }

    @Given("the maximum trip duration is {int} minutes")
    public void theMaximumTripDurationIs(int minutes) {
        servicePolicyRepository.save(new ServicePolicy(minutes, BEFORE_THE_SCENARIO));
    }

    @When("the client manager sets the maximum trip duration to {int} minutes")
    public void theClientManagerSetsTheMaximumTripDuration(int minutes) throws Exception {
        expectedRefusal = HttpStatus.BAD_REQUEST;
        response = setMaxTripMinutes(clientManager(), minutes);
    }

    @When("the client manager sets the maximum trip duration to {int} minutes at {string}")
    public void theClientManagerSetsTheMaximumTripDurationAt(int minutes, String time)
            throws Exception {
        clock.setInstant(Instant.parse(time));
        theClientManagerSetsTheMaximumTripDuration(minutes);
        response.andExpect(status().isOk());
    }

    @When("an operator sets the maximum trip duration to {int} minutes")
    public void anOperatorSetsTheMaximumTripDuration(int minutes) throws Exception {
        response = setMaxTripMinutes(user("sofia").roles("OPERATOR"), minutes);
    }

    @When("the client manager sets the dock capacity of {string} to {int}")
    public void theClientManagerSetsTheDockCapacity(String name, int dockCapacity)
            throws Exception {
        Station station = stationRepository.findAll().stream()
                .filter(candidate -> candidate.getName().equals(name))
                .findFirst()
                .orElseThrow();
        expectedRefusal = HttpStatus.CONFLICT;
        String allowedTypes = station.getAllowedTypes().stream()
                .map(type -> "\"" + type.name() + "\"")
                .collect(Collectors.joining(", "));
        response = mockMvc.perform(put("/api/client/stations/" + station.getId() + "/rules")
                .with(clientManager())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dockCapacity\": " + dockCapacity
                        + ", \"allowedTypes\": [" + allowedTypes + "]}"));
    }

    @When("the client manager allows only {string} at {string}")
    public void theClientManagerAllowsOnly(String type, String name) throws Exception {
        Station station = stationRepository.findAll().stream()
                .filter(candidate -> candidate.getName().equals(name))
                .findFirst()
                .orElseThrow();
        expectedRefusal = HttpStatus.BAD_REQUEST;
        response = mockMvc.perform(put("/api/client/stations/" + station.getId() + "/rules")
                .with(clientManager())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dockCapacity\": " + station.getDockCapacity()
                        + ", \"allowedTypes\": [\"" + type + "\"]}"));
    }

    @Then("the change is accepted")
    public void theChangeIsAccepted() throws Exception {
        response.andExpect(status().isOk());
    }

    @Then("the change is refused")
    public void theChangeIsRefused() throws Exception {
        response.andExpect(status().is(expectedRefusal.value()));
    }

    @Then("the change is forbidden")
    public void theChangeIsForbidden() throws Exception {
        response.andExpect(status().isForbidden());
    }

    private ResultActions setMaxTripMinutes(RequestPostProcessor caller, int minutes)
            throws Exception {
        return mockMvc.perform(put(RULES_URL)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"maxTripMinutes\": " + minutes + "}"));
    }

    private static RequestPostProcessor clientManager() {
        return user("paulo").roles("CLIENT_MANAGER");
    }
}
