package com.tenantbot.service;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.UUID;

@Service
public class UsageService {
    public static final int FREE_MONTHLY_LIMIT = 100;
    public static final int PRO_MONTHLY_LIMIT = 5_000;
    private final JdbcTemplate jdbc;

    public UsageService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Atomically reserves one question slot; concurrent requests cannot exceed the plan limit. */
    public LocalDate reserveQuestion(UUID tenantId) {
        try {
            return jdbc.queryForObject("""
                INSERT INTO tenant_monthly_usage(tenant_id, period_start, questions_used)
                VALUES (?, date_trunc('month', CURRENT_DATE)::date, 1)
                ON CONFLICT (tenant_id, period_start) DO UPDATE
                  SET questions_used = tenant_monthly_usage.questions_used + 1
                  WHERE tenant_monthly_usage.questions_used < (
                    SELECT CASE plan WHEN 'PRO' THEN ? ELSE ? END FROM tenants WHERE id=? AND active=TRUE
                  )
                RETURNING period_start
                """, LocalDate.class, tenantId, PRO_MONTHLY_LIMIT, FREE_MONTHLY_LIMIT, tenantId);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Monthly question limit reached. Upgrade your plan to continue.");
        }
    }

    /**
     * Releases a reservation when the downstream AI request fails. The guarded update
     * prevents the counter from becoming negative if a retry or duplicate cleanup occurs.
     */
    public void releaseQuestion(UUID tenantId, LocalDate periodStart) {
        if (periodStart == null) return;
        jdbc.update("""
            UPDATE tenant_monthly_usage
            SET questions_used = questions_used - 1
            WHERE tenant_id = ? AND period_start = ? AND questions_used > 0
            """, tenantId, periodStart);
        jdbc.update("""
            DELETE FROM tenant_monthly_usage
            WHERE tenant_id = ? AND period_start = ? AND questions_used = 0
            """, tenantId, periodStart);
    }

    public record Usage(String plan, int questionsUsed, int monthlyLimit, int remaining, LocalDate periodStart) {}

    public Usage current(UUID tenantId) {
        return jdbc.queryForObject("""
            SELECT t.plan, COALESCE(u.questions_used,0) AS used,
                   CASE t.plan WHEN 'PRO' THEN ? ELSE ? END AS monthly_limit,
                   date_trunc('month', CURRENT_DATE)::date AS period_start
            FROM tenants t LEFT JOIN tenant_monthly_usage u
              ON u.tenant_id=t.id AND u.period_start=date_trunc('month', CURRENT_DATE)::date
            WHERE t.id=?
            """, (rs, row) -> {
                int used = rs.getInt("used");
                int limit = rs.getInt("monthly_limit");
                return new Usage(rs.getString("plan"), used, limit, Math.max(0, limit-used),
                    rs.getDate("period_start").toLocalDate());
            }, PRO_MONTHLY_LIMIT, FREE_MONTHLY_LIMIT, tenantId);
    }
}
