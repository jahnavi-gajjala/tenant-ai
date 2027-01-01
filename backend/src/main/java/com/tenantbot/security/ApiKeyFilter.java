package com.tenantbot.security;

import com.tenantbot.service.TenantService;
import com.tenantbot.service.RateLimitService;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;

@Component
public class ApiKeyFilter extends OncePerRequestFilter {
    private final TenantService tenants;
    private final RateLimitService rateLimits;
    public ApiKeyFilter(TenantService tenants, RateLimitService rateLimits) {
        this.tenants = tenants; this.rateLimits = rateLimits;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("/api/v1/chat".equals(request.getRequestURI())
            && "POST".equalsIgnoreCase(request.getMethod()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        UUID tenantId = tenants.findActiveTenantIdByApiKey(req.getHeader("X-API-Key"));
        if (tenantId == null) {
            JsonErrors.write(res, HttpServletResponse.SC_UNAUTHORIZED, "Missing or invalid API key");
            return;
        }
        try {
            rateLimits.checkChatRequest(tenantId);
        } catch (org.springframework.web.server.ResponseStatusException ex) {
            res.setHeader("Retry-After", "60");
            JsonErrors.write(res, ex.getStatusCode().value(),
                ex.getReason() == null ? "Too many requests" : ex.getReason());
            return;
        }
        req.setAttribute("tenantId", tenantId);
        chain.doFilter(req, res);
    }
}
