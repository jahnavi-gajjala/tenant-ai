package com.tenantbot.api;

import com.tenantbot.service.DocumentService;
import com.tenantbot.service.RagService;
import com.tenantbot.service.DashboardService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
class Controllers {
    private final DocumentService docs;
    private final RagService rag;
    private final DashboardService dashboard;

    Controllers(DocumentService docs, RagService rag, DashboardService dashboard) {
        this.docs = docs; this.rag = rag; this.dashboard = dashboard;
    }

    @PostMapping(value="/documents", consumes="multipart/form-data")
    DocumentService.Result upload(@RequestParam("file") MultipartFile file, HttpServletRequest req) throws IOException {
        return docs.ingest(tenantId(req), file);
    }

    @GetMapping("/documents")
    java.util.List<DashboardService.DocumentItem> documents(HttpServletRequest req) {
        return dashboard.documents(tenantId(req));
    }

    @DeleteMapping("/documents/{documentId}")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    void deleteDocument(@PathVariable UUID documentId, HttpServletRequest req) {
        dashboard.deleteDocument(tenantId(req), documentId);
    }

    @GetMapping("/dashboard/chat-history")
    java.util.List<DashboardService.ChatItem> chatHistory(HttpServletRequest req) {
        return dashboard.chatHistory(tenantId(req));
    }

    @GetMapping("/dashboard/summary")
    DashboardService.Summary summary(HttpServletRequest req) {
        return dashboard.summary(tenantId(req));
    }

    record Ask(@NotBlank String question) {}

    /** Playground inside the dashboard: authenticated by the session cookie, not the widget key. */
    @PostMapping("/dashboard/ask")
    RagService.Result dashboardAsk(@Valid @RequestBody Ask ask, HttpServletRequest req) {
        return rag.ask(tenantId(req), ask.question());
    }

    @PostMapping("/chat")
    RagService.Result chat(@Valid @RequestBody Ask ask, HttpServletRequest req) {
        return rag.ask(tenantId(req), ask.question());
    }

    private UUID tenantId(HttpServletRequest req) { return (UUID) req.getAttribute("tenantId"); }
}
