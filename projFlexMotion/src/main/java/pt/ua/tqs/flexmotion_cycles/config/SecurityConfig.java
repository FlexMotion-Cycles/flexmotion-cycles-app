package pt.ua.tqs.flexmotion_cycles.config;

import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import jakarta.servlet.DispatcherType;
import pt.ua.tqs.flexmotion_cycles.domain.Role;

/**
 * Access rules of the REST API: each area belongs to one role and any other role gets 403
 * (US-02). Users log in at /api/auth/login and send the JWT they get back as a bearer token
 * (US-01); its roles claim gives the role.
 */
@Configuration
@Import(JwtConfig.class)
public class SecurityConfig {

    /** Web UI pages: public shells, their data comes from the (protected) REST API. */
    private static final String[] PUBLIC_PAGES = {"/", "/login", "/signup", "/confirm-email",
            "/stations", "/dashboard", "/payments", "/accessible", "/operator", "/hub",
            "/maintenance", "/fleet", "/client", "/admin"};

    /** Account endpoints called before having a token. */
    private static final String[] PUBLIC_ACCOUNT_ENDPOINTS =
            {"/api/auth/signup", "/api/auth/confirm-email", "/api/auth/login"};

    private static final String ROLE_PREFIX = "ROLE_";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // Stateless REST API authenticated per request, no session cookie to protect.
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        // Error pages (404, 500) of public requests must not turn into 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // Used by the Docker Compose and CI health checks.
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                                .permitAll()
                        // CSS, JS, images and favicon of the web UI.
                        .requestMatchers(PathRequest.toStaticResources().atCommonLocations())
                                .permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_PAGES).permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_ACCOUNT_ENDPOINTS).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/stations/**",
                                "/api/accessible-vehicle-types")
                                .hasRole(Role.END_USER.name())
                        .requestMatchers("/api/stations/**", "/api/vehicles/**")
                                .hasRole(Role.OPERATOR.name())
                        .requestMatchers("/api/maintenance-tickets/**", "/api/operator/**")
                                .hasRole(Role.OPERATOR.name())
                        .requestMatchers("/api/trips/**", "/api/reservations/**",
                                "/api/accessible-bookings/**", "/api/payment-methods/**",
                                "/api/payments/**")
                                .hasRole(Role.END_USER.name())
                        .requestMatchers("/api/client/**")
                                .hasRole(Role.CLIENT_MANAGER.name())
                        .requestMatchers("/api/admin/**")
                                .hasRole(Role.ADMIN.name())
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
        return http.build();
    }

    /** Passwords are stored as BCrypt hashes, never in plain text (US-01). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** The token's roles claim becomes ROLE_* authorities, as hasRole(...) expects. */
    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName(JwtConfig.ROLES_CLAIM);
        roles.setAuthorityPrefix(ROLE_PREFIX);
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}