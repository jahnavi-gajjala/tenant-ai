package com.tenantbot.billing;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhooks/stripe")
public class StripeWebhookController {
    private final BillingService billing;
    public StripeWebhookController(BillingService billing) { this.billing = billing; }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    void receive(@RequestBody String payload, @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        billing.handleWebhook(payload, signature);
    }
}
