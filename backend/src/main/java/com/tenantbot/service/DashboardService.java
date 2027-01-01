package com.tenantbot.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class DashboardService {
    private final JdbcTemplate jdbc;
    private final UsageService usage;

    public DashboardService(JdbcTemplate jdbc, UsageService usage) { this.jdbc = jdbc; this.usage = usage; }

    public record DocumentItem(UUID id, String filename, String contentType,
                               OffsetDateTime createdAt, int chunks) {}
    public record Summary(int documentCount, int chunkCount, int questionCount, UsageService.Usage usage) {}
    public record ChatItem(UUID id, String question, String answer, OffsetDateTime createdAt) {}

    public List<DocumentItem> documents(UUID tenantId) {
        return jdbc.query("""
            SELECT d.id, d.filename, d.content_type, d.created_at,
                   COUNT(c.id)::int AS chunks
            FROM documents d
            LEFT JOIN document_chunks c ON c.document_id=d.id AND c.tenant_id=d.tenant_id
            WHERE d.tenant_id=?
            GROUP BY d.id
            ORDER BY d.created_at DESC
            """, (rs, row) -> new DocumentItem(
                rs.getObject("id", UUID.class), rs.getString("filename"),
                rs.getString("content_type"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getInt("chunks")), tenantId);
    }

    public void deleteDocument(UUID tenantId, UUID documentId) {
        int deleted = jdbc.update("DELETE FROM documents WHERE id=? AND tenant_id=?", documentId, tenantId);
        if (deleted == 0) throw new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.NOT_FOUND, "Document not found in this workspace");
    }

    public List<ChatItem> chatHistory(UUID tenantId) {
        return jdbc.query("""
            SELECT id, question, answer, created_at FROM chat_messages
            WHERE tenant_id=? ORDER BY created_at DESC LIMIT 50
            """, (rs, row) -> new ChatItem(rs.getObject("id", UUID.class), rs.getString("question"),
                rs.getString("answer"), rs.getObject("created_at", OffsetDateTime.class)), tenantId);
    }

    public Summary summary(UUID tenantId) {
        var counts = jdbc.queryForObject("""
            SELECT
              (SELECT COUNT(*) FROM documents WHERE tenant_id=?)::int AS documents,
              (SELECT COUNT(*) FROM document_chunks WHERE tenant_id=?)::int AS chunks,
              (SELECT COUNT(*) FROM chat_messages WHERE tenant_id=?)::int AS questions
            """, (rs, row) -> new int[]{rs.getInt("documents"), rs.getInt("chunks"), rs.getInt("questions")}, tenantId, tenantId, tenantId);
        return new Summary(counts[0], counts[1], counts[2], usage.current(tenantId));
    }
}
