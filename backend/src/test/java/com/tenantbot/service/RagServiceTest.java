package com.tenantbot.service;

import com.tenantbot.config.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class RagServiceTest {
    @Test
    void releasesReservedQuestionWhenEmbeddingProviderFails() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AiClient ai = mock(AiClient.class);
        UsageService usage = mock(UsageService.class);
        UUID tenantId = UUID.randomUUID();
        when(usage.reserveQuestion(tenantId)).thenReturn(LocalDate.now());
        when(ai.embed("Where is my order?")).thenThrow(new IllegalStateException("provider unavailable"));

        RagService service = new RagService(jdbc, ai, new Properties.Rag(0.72, 5), usage);

        assertThrows(IllegalStateException.class, () -> service.ask(tenantId, "Where is my order?"));
        verify(usage).reserveQuestion(tenantId);
        verify(usage).releaseQuestion(eq(tenantId), any(LocalDate.class));
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsBlankQuestionBeforeReservingUsage() {
        UsageService usage = mock(UsageService.class);
        RagService service = new RagService(mock(JdbcTemplate.class), mock(AiClient.class),
            new Properties.Rag(0.72, 5), usage);

        assertThrows(IllegalArgumentException.class, () -> service.ask(UUID.randomUUID(), "  "));
        verifyNoInteractions(usage);
    }
}
