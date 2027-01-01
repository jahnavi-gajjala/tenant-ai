package com.tenantbot.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * Only the public widget endpoint (POST /api/v1/chat) is open to other websites.
 * It runs as the first servlet filter, so rejected requests (bad key, rate limit) still
 * reach the widget with a readable error instead of a blocked-by-CORS failure.
 * Dashboard endpoints stay same-origin only.
 */
@Configuration
public class CorsConfig {
    @Bean
    FilterRegistrationBean<CorsFilter> widgetCorsFilter(
            @Value("${app.cors.allowed-origin-patterns:*}") String configuredOrigins) {
        List<String> patterns = Arrays.stream(configuredOrigins.split(","))
            .map(String::trim).filter(origin -> !origin.isBlank()).toList();
        if (patterns.isEmpty()) throw new IllegalArgumentException("At least one CORS origin pattern must be configured");

        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(patterns);
        config.setAllowedMethods(List.of("POST", "OPTIONS"));
        config.setAllowedHeaders(List.of("Content-Type", "X-API-Key"));
        config.setExposedHeaders(List.of("Retry-After"));
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/chat", config);

        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
