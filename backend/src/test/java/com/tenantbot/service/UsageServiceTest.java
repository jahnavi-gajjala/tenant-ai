package com.tenantbot.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;
import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class UsageServiceTest {
    @Test
    void releaseQuestionUsesGuardedDecrementAndRemovesEmptyBucket() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        UsageService service = new UsageService(jdbc);
        UUID tenantId = UUID.randomUUID();

        service.releaseQuestion(tenantId, LocalDate.now());

        verify(jdbc).update(contains("questions_used = questions_used - 1"), eq(tenantId), any());
        verify(jdbc).update(contains("questions_used = 0"), eq(tenantId), any());
    }
}
