package com.tenantbot.security;

import com.tenantbot.api.AuthController;
import com.tenantbot.service.AuthService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
public class SessionAuthFilter extends OncePerRequestFilter {
    private final AuthService auth;
    public SessionAuthFilter(AuthService auth) { this.auth = auth; }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        boolean authStateChange = path.startsWith("/api/v1/auth/") && isUnsafe(request.getMethod());
        boolean protectedPath = path.startsWith("/api/v1/documents")
            || path.startsWith("/api/v1/dashboard/")
            || path.startsWith("/api/v1/billing/")
            || path.equals("/api/v1/auth/widget-key/rotate")
            || path.equals("/api/v1/auth/logout");
        return (!protectedPath && !authStateChange) || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Same-origin browser requests carry Origin on unsafe methods. Reject cross-origin
        // state changes while still allowing command-line clients that omit Origin.
        if (isUnsafe(request.getMethod()) && request.getHeader("Origin") != null) {
            String expected = request.getScheme() + "://" + request.getServerName()
                + (request.getServerPort() == 80 || request.getServerPort() == 443 ? "" : ":" + request.getServerPort());
            if (!expected.equalsIgnoreCase(request.getHeader("Origin"))) {
                JsonErrors.write(response, HttpServletResponse.SC_FORBIDDEN, "Cross-origin request rejected");
                return;
            }
        }
        boolean publicAuthAction = request.getRequestURI().equals("/api/v1/auth/register")
            || request.getRequestURI().equals("/api/v1/auth/login");
        if (publicAuthAction) {
            chain.doFilter(request, response);
            return;
        }
        UUID tenantId = auth.findTenantId(AuthController.readCookie(request));
        if (tenantId == null) {
            JsonErrors.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Please sign in to access this workspace");
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        request.setAttribute("tenantId", tenantId);
        chain.doFilter(request, response);
    }

    private boolean isUnsafe(String method) {
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
            || "PATCH".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method);
    }
}
