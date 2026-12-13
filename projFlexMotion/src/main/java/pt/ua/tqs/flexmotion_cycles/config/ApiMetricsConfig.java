package pt.ua.tqs.flexmotion_cycles.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import pt.ua.tqs.flexmotion_cycles.boundary.ApiMetricsFilter;
import pt.ua.tqs.flexmotion_cycles.services.TechnicalMetricsRecorder;

@Configuration
public class ApiMetricsConfig {

    @Bean
    FilterRegistrationBean<ApiMetricsFilter> apiMetricsFilter(
            TechnicalMetricsRecorder metricsRecorder) {
        FilterRegistrationBean<ApiMetricsFilter> registration =
                new FilterRegistrationBean<>(new ApiMetricsFilter(metricsRecorder));
        registration.addUrlPatterns("/api/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
