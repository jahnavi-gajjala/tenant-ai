package com.tenantbot.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** Fixed-window per-tenant limiter backed by PostgreSQL, safe across multiple app instances. */
@Service
public class RateLimitService {
    private final JdbcTemplate jdbc;
    private final int requestsPerMinute;

    public RateLimitService(JdbcTemplate jdbc,
            @Value("${app.rate-limit.chat-per-minute:30}") int requestsPerMinute) {
        this.jdbc = jdbc;
        this.requestsPerMinute = Math.max(1, requestsPerMinute);
    }

    public void checkChatRequest(UUID tenantId) {
        try {
            jdbc.queryForObject("""
                INSERT INTO tenant_rate_limits(tenant_id, window_start, request_count)
                VALUES (?, date_trunc('minute', NOW()), 1)
                ON CONFLICT (tenant_id, window_start) DO UPDATE
                  SET request_count = tenant_rate_limits.request_count + 1
                  WHERE tenant_rate_limits.request_count < ?
                RETURNING request_count
                """, Integer.class, tenantId, requestsPerMinute);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Too many chat requests. Please wait a minute and try again.");
        }
    }
}
