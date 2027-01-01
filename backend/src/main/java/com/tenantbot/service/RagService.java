package com.tenantbot.service;

import com.tenantbot.config.Properties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class RagService {
    private final JdbcTemplate jdbc;
    private final AiClient ai;
    private final Properties.Rag cfg;
    private final UsageService usage;

    public RagService(JdbcTemplate jdbc, AiClient ai, Properties.Rag cfg, UsageService usage) {
        this.jdbc = jdbc;
        this.ai = ai;
        this.cfg = cfg;
        this.usage = usage;
    }

    public record Source(String filename, String content, double similarity) {}
    public record Result(String answer, List<Source> sources) {}

    public Result ask(UUID tenantId, String question) {
        if (question == null || question.isBlank()) throw new IllegalArgumentException("Question is required");
        if (question.length() > 4000) throw new IllegalArgumentException("Question must be 4,000 characters or fewer");

        java.time.LocalDate usagePeriod = usage.reserveQuestion(tenantId);
        try {
            String vector = "[" + String.join(",", ai.embed(question).stream().map(String::valueOf).toList()) + "]";
            List<Source> rows = jdbc.query(
                "SELECT d.filename,c.content,1-(c.embedding <=> ?::vector) AS similarity " +
                    "FROM document_chunks c JOIN documents d ON d.id=c.document_id AND d.tenant_id=c.tenant_id " +
                    "WHERE c.tenant_id=? ORDER BY c.embedding <=> ?::vector LIMIT ?",
                (rs, n) -> new Source(rs.getString("filename"), rs.getString("content"), rs.getDouble("similarity")),
                vector, tenantId, vector, cfg.topK());

            boolean refused = rows.isEmpty() || rows.get(0).similarity() < cfg.minSimilarity();
            String answer;
            if (refused) {
                answer = "I don't know based on the uploaded documents.";
            } else {
                String context = String.join("\n\n---\n\n",
                    rows.stream().map(source -> "SOURCE: " + source.filename() + "\n" + source.content()).toList());
                answer = ai.answer(question, context);
            }

            jdbc.update("INSERT INTO chat_messages(id,tenant_id,question,answer) VALUES (?,?,?,?)",
                UUID.randomUUID(), tenantId, question, answer);
            return new Result(answer, refused ? List.of() : rows);
        } catch (RuntimeException ex) {
            // Do not charge a workspace for provider/network/database failures.
            try {
                usage.releaseQuestion(tenantId, usagePeriod);
            } catch (RuntimeException releaseError) {
                ex.addSuppressed(releaseError);
            }
            throw ex;
        }
    }
}
