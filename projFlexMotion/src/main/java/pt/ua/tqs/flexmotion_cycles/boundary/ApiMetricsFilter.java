package pt.ua.tqs.flexmotion_cycles.boundary;

import java.io.IOException;
import java.time.Duration;

import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalMetricsRecorder;

public class ApiMetricsFilter extends OncePerRequestFilter {

    private final TechnicalMetricsRecorder metricsRecorder;

    public ApiMetricsFilter(TechnicalMetricsRecorder metricsRecorder) {
        this.metricsRecorder = metricsRecorder;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        long startedAt = System.nanoTime();
        boolean failed = true;
        try {
            chain.doFilter(request, response);
            failed = false;
        } finally {
            metricsRecorder.recordRequest(Duration.ofNanos(System.nanoTime() - startedAt),
                    failed || response.getStatus() >= HttpStatus.INTERNAL_SERVER_ERROR.value());
        }
    }
}
