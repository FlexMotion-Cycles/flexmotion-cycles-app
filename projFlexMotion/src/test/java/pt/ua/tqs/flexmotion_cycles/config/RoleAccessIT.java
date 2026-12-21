package pt.ua.tqs.flexmotion_cycles.config;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.Role;

/** Every API feature against every role: only the owner role gets through (US-02). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoleAccessIT {

    private static final long ANY_ID = 999L;
    private static final String ANY_ACCOUNT = "someone@valeclaro.test";
    private static final String EMPTY_JSON = "{}";

    /** Each feature of the API and the only role that may use it. */
    enum Feature {
        SEARCH_STATIONS(HttpMethod.GET, "/api/stations", Role.END_USER),
        REGISTER_STATION(HttpMethod.POST, "/api/stations", Role.OPERATOR),
        REGISTER_VEHICLE(HttpMethod.POST, "/api/vehicles", Role.OPERATOR),
        DEACTIVATE_VEHICLE(HttpMethod.PATCH, "/api/vehicles/" + ANY_ID + "/deactivate",
                Role.OPERATOR),
        ACTIVATE_VEHICLE(HttpMethod.PATCH, "/api/vehicles/" + ANY_ID + "/activate",
                Role.OPERATOR),
        REMOVE_VEHICLE(HttpMethod.PATCH, "/api/vehicles/" + ANY_ID + "/remove",
                Role.OPERATOR),
        UNLOCK_VEHICLE(HttpMethod.POST, "/api/trips", Role.END_USER),
        VIEW_TRIP(HttpMethod.GET, "/api/trips/" + ANY_ID, Role.END_USER),
        RESERVE_VEHICLE(HttpMethod.POST, "/api/reservations", Role.END_USER),
        LIST_PENDING_PAYMENTS(HttpMethod.GET, "/api/payments/pending", Role.END_USER),
        SETTLE_PAYMENT(HttpMethod.POST, "/api/payments/" + ANY_ID + "/settle", Role.END_USER),
        CHANGE_USER_ROLE(HttpMethod.PUT, "/api/admin/users/" + ANY_ID + "/role", Role.ADMIN),
        SEARCH_ACCESSIBLE_HUBS(HttpMethod.GET, "/api/stations/accessible", Role.END_USER),
        LIST_ACCESSIBLE_VEHICLE_TYPES(HttpMethod.GET, "/api/accessible-vehicle-types",
                Role.END_USER),
        BOOK_ACCESSIBLE_VEHICLE(HttpMethod.POST, "/api/accessible-bookings", Role.END_USER),
        LIST_ACCESSIBLE_BOOKINGS(HttpMethod.GET, "/api/accessible-bookings", Role.END_USER),
        VIEW_ACCESSIBLE_BOOKING(HttpMethod.GET, "/api/accessible-bookings/" + ANY_ID,
                Role.END_USER),
        VIEW_RULES_OF_USE(HttpMethod.GET, "/api/client/rules-of-use", Role.CLIENT_MANAGER),
        LIST_STATION_RULES(HttpMethod.GET, "/api/client/stations", Role.CLIENT_MANAGER),
        CHANGE_MAX_TRIP_DURATION(HttpMethod.PUT, "/api/client/rules-of-use",
                Role.CLIENT_MANAGER),
        CHANGE_STATION_RULES(HttpMethod.PUT, "/api/client/stations/" + ANY_ID + "/rules",
                Role.CLIENT_MANAGER),
        LIST_SUPPORT_NEEDS(HttpMethod.GET, "/api/client/support-needs", Role.CLIENT_MANAGER),
        CREATE_SUPPORT_NEED(HttpMethod.POST, "/api/client/support-needs", Role.CLIENT_MANAGER),
        CHANGE_SUPPORT_NEED(HttpMethod.PUT, "/api/client/support-needs/" + ANY_ID,
                Role.CLIENT_MANAGER),
        ASSIGN_HUB_TECHNICIAN(HttpMethod.PUT,
                "/api/admin/stations/" + ANY_ID + "/technicians/" + ANY_ID, Role.ADMIN),
        REMOVE_HUB_TECHNICIAN(HttpMethod.DELETE,
                "/api/admin/stations/" + ANY_ID + "/technicians/" + ANY_ID, Role.ADMIN),
        LIST_USERS(HttpMethod.GET, "/api/admin/users", Role.ADMIN),
        LIST_HUBS(HttpMethod.GET, "/api/admin/hubs", Role.ADMIN),
        LIST_MAINTENANCE_TICKETS(HttpMethod.GET, "/api/maintenance-tickets", Role.OPERATOR),
        LIST_TICKET_TECHNICIANS(HttpMethod.GET, "/api/maintenance-tickets/technicians",
                Role.OPERATOR),
        VIEW_BOOKING_PASSENGER(HttpMethod.GET, "/api/operator/accessible-bookings/" + ANY_ID,
                Role.OPERATOR),
        VIEW_CONTRACT_INDICATORS(HttpMethod.GET, "/api/client/indicators", Role.CLIENT_MANAGER);

        private final HttpMethod method;
        private final String path;
        private final Role owner;

        Feature(HttpMethod method, String path, Role owner) {
            this.method = method;
            this.path = path;
            this.owner = owner;
        }
    }

    private final MockMvc mockMvc;

    @Autowired
    RoleAccessIT(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    static List<Arguments> ownerOfEachFeature() {
        List<Arguments> cases = new ArrayList<>();
        for (Feature feature : Feature.values()) {
            cases.add(Arguments.of(feature, feature.owner));
        }
        return cases;
    }

    static List<Arguments> otherRolesOfEachFeature() {
        List<Arguments> cases = new ArrayList<>();
        for (Feature feature : Feature.values()) {
            for (Role role : Role.values()) {
                if (role != feature.owner) {
                    cases.add(Arguments.of(feature, role));
                }
            }
        }
        return cases;
    }

    @ParameterizedTest(name = "{1} uses {0}")
    @MethodSource("ownerOfEachFeature")
    @Requirement("FM-20")
    void roleReachesItsOwnFeature(Feature feature, Role role) throws Exception {
        int status = perform(feature, role).andReturn().getResponse().getStatus();

        assertThat(status).isNotIn(HttpStatus.UNAUTHORIZED.value(), HttpStatus.FORBIDDEN.value());
    }

    @ParameterizedTest(name = "{1} is forbidden from {0}")
    @MethodSource("otherRolesOfEachFeature")
    @Requirement("FM-20")
    void requestToAnotherRolesFeatureIsForbidden(Feature feature, Role role) throws Exception {
        perform(feature, role).andExpect(status().isForbidden());
    }

    @Test
    @Requirement("FM-20")
    void stationSearchIsNoLongerPublic() throws Exception {
        mockMvc.perform(get(Feature.SEARCH_STATIONS.path))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0} needs a login")
    @EnumSource(value = Feature.class,
            names = {"SEARCH_ACCESSIBLE_HUBS", "LIST_ACCESSIBLE_VEHICLE_TYPES",
                    "BOOK_ACCESSIBLE_VEHICLE", "VIEW_ACCESSIBLE_BOOKING"})
    @Requirement("FM-34")
    void accessibleServiceNeedsALogin(Feature feature) throws Exception {
        mockMvc.perform(request(feature.method, feature.path))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions perform(Feature feature, Role role) throws Exception {
        return mockMvc.perform(request(feature.method, feature.path)
                .with(user(ANY_ACCOUNT).roles(role.name()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(EMPTY_JSON));
    }
}