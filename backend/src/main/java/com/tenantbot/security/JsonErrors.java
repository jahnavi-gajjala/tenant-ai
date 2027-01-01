package com.tenantbot.security;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/** Writes {"error":"..."} from servlet filters, matching the shape of ApiExceptionHandler. */
final class JsonErrors {
    private JsonErrors() {}

    static void write(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        String safe = message.replace("\\", "\\\\").replace("\"", "\\\"");
        response.getWriter().write("{\"error\":\"" + safe + "\"}");
    }
}
