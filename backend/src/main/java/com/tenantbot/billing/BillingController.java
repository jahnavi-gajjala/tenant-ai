package com.tenantbot.billing;

import com.tenantbot.api.AuthController;
import com.tenantbot.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/billing")
public class BillingController {
    private final BillingService billing;
    private final AuthService auth;
    public BillingController(BillingService billing, AuthService auth) { this.billing = billing; this.auth = auth; }

    @GetMapping("/status")
    BillingService.BillingStatus status(HttpServletRequest request) { return billing.status(tenantId(request)); }

    @PostMapping("/checkout")
    Map<String,String> checkout(HttpServletRequest request) {
        var profile = auth.findProfile(AuthController.readCookie(request));
        if (profile == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in");
        return Map.of("url", billing.createCheckout(profile.tenantId(), profile.email()));
    }

    @PostMapping("/portal")
    Map<String,String> portal(HttpServletRequest request) { return Map.of("url", billing.createPortal(tenantId(request))); }

    private UUID tenantId(HttpServletRequest request) {
        UUID tenantId = auth.findTenantId(AuthController.readCookie(request));
        if (tenantId == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in");
        return tenantId;
    }
}
