package pt.ua.tqs.flexmotion_cycles.boundary;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletResponse;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalMetricsRecorder;

@ExtendWith(MockitoExtension.class)
class ApiMetricsFilterTest {

    @Mock
    private TechnicalMetricsRecorder metricsRecorder;

    private ApiMetricsFilter filter;

    @BeforeEach
    void setUp() {
        filter = new ApiMetricsFilter(metricsRecorder);
    }

    @ParameterizedTest(name = "status {0}: server error {1}")
    @CsvSource({"200, false", "499, false", "500, true"})
    @Requirement("FM-42")
    void recordsEveryRequestAndWhetherItEndedInAServerError(int status, boolean serverError)
            throws Exception {
        filter.doFilter(new MockHttpServletRequest("GET", "/api/stations"),
                new MockHttpServletResponse(),
                (request, response) -> ((HttpServletResponse) response).setStatus(status));

        verify(metricsRecorder).recordRequest(any(Duration.class), eq(serverError));
    }

    @Test
    @Requirement("FM-42")
    void anUnhandledFailureCountsAsAServerError() {
        assertThatThrownBy(() -> filter.doFilter(
                new MockHttpServletRequest("GET", "/api/stations"),
                new MockHttpServletResponse(),
                (request, response) -> {
                    throw new ServletException("failure");
                }))
                .isInstanceOf(ServletException.class);

        verify(metricsRecorder).recordRequest(any(Duration.class), eq(true));
    }
}
