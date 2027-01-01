package com.tenantbot.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class BillingService {
    private static final String STRIPE_API = "https://api.stripe.com/v1";
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final RestClient http;
    private final String secretKey;
    private final String webhookSecret;
    private final String proPriceId;
    private final String appBaseUrl;

    public BillingService(JdbcTemplate jdbc, ObjectMapper mapper,
            @Value("${stripe.secret-key:}") String secretKey,
            @Value("${stripe.webhook-secret:}") String webhookSecret,
            @Value("${stripe.pro-price-id:}") String proPriceId,
            @Value("${app.base-url:http://localhost:8080}") String appBaseUrl) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.secretKey = secretKey;
        this.webhookSecret = webhookSecret;
        this.proPriceId = proPriceId;
        this.appBaseUrl = appBaseUrl.replaceAll("/$", "");
        this.http = RestClient.builder().build();
    }

    public record BillingStatus(String plan, String subscriptionStatus, String currentPeriodEnd,
                                boolean billingConfigured, boolean hasCustomer) {}

    public BillingStatus status(UUID tenantId) {
        return jdbc.queryForObject("""
            SELECT plan, COALESCE(subscription_status,'none') AS subscription_status,
                   current_period_end, stripe_customer_id
            FROM tenants WHERE id=?
            """, (rs, row) -> {
                var end = rs.getTimestamp("current_period_end");
                return new BillingStatus(rs.getString("plan"), rs.getString("subscription_status"),
                    end == null ? null : end.toInstant().toString(), configured(), rs.getString("stripe_customer_id") != null);
            }, tenantId);
    }

    public String createCheckout(UUID tenantId, String email) {
        requireCheckoutConfigured();
        String customerId = jdbc.queryForObject("SELECT stripe_customer_id FROM tenants WHERE id=?", String.class, tenantId);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("mode", "subscription");
        form.add("line_items[0][price]", proPriceId);
        form.add("line_items[0][quantity]", "1");
        form.add("success_url", appBaseUrl + "/?billing=success");
        form.add("cancel_url", appBaseUrl + "/?billing=cancelled");
        form.add("client_reference_id", tenantId.toString());
        form.add("metadata[tenant_id]", tenantId.toString());
        form.add("subscription_data[metadata][tenant_id]", tenantId.toString());
        if (customerId != null && !customerId.isBlank()) form.add("customer", customerId);
        else form.add("customer_email", email);
        JsonNode response = stripePost("/checkout/sessions", form);
        return requiredText(response, "url");
    }

    public String createPortal(UUID tenantId) {
        requireCheckoutConfigured();
        String customerId = jdbc.queryForObject("SELECT stripe_customer_id FROM tenants WHERE id=?", String.class, tenantId);
        if (customerId == null || customerId.isBlank())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No billing account exists yet. Subscribe to PRO first.");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("customer", customerId);
        form.add("return_url", appBaseUrl + "/");
        return requiredText(stripePost("/billing_portal/sessions", form), "url");
    }

    @Transactional
    public void handleWebhook(String payload, String signatureHeader) {
        verifySignature(payload, signatureHeader);
        final JsonNode event;
        try { event = mapper.readTree(payload); }
        catch (Exception ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid webhook JSON"); }
        String eventId = text(event, "id");
        String eventType = text(event, "type");
        long eventCreated = event.path("created").asLong(-1);
        JsonNode object = event.path("data").path("object");
        if (eventId == null || eventType == null || eventCreated < 0 || object.isMissingNode())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed Stripe event");
        processEvent(eventId, eventType, eventCreated, object);
    }

    private void processEvent(String eventId, String eventType, long eventCreated, JsonNode object) {
        int inserted = jdbc.update("INSERT INTO billing_events(event_id,event_type) VALUES (?,?) ON CONFLICT(event_id) DO NOTHING", eventId, eventType);
        if (inserted == 0) return; // Stripe retries are safe and idempotent.

        if ("checkout.session.completed".equals(eventType)) {
            UUID tenantId = uuid(text(object.path("metadata"), "tenant_id"));
            String customer = text(object, "customer");
            String subscription = text(object, "subscription");
            if (tenantId != null) jdbc.update("""
                UPDATE tenants SET stripe_customer_id=COALESCE(?,stripe_customer_id),
                  stripe_subscription_id=COALESCE(?,stripe_subscription_id), updated_at=NOW()
                WHERE id=?
                """, customer, subscription, tenantId);
            return;
        }

        if (eventType.startsWith("customer.subscription.")) {
            UUID tenantId = uuid(text(object.path("metadata"), "tenant_id"));
            String subscriptionId = text(object, "id");
            String customer = text(object, "customer");
            String status = text(object, "status");
            if (status == null) status = "canceled";
            boolean entitled = "active".equals(status) || "trialing".equals(status);
            Long periodEnd = object.path("current_period_end").isNumber() ? object.path("current_period_end").asLong() : null;
            java.sql.Timestamp periodEndTimestamp = periodEnd == null ? null
                : java.sql.Timestamp.from(Instant.ofEpochSecond(periodEnd));
            if (tenantId != null) {
                jdbc.update("""
                    UPDATE tenants SET plan=?, subscription_status=?, stripe_customer_id=COALESCE(?,stripe_customer_id),
                      stripe_subscription_id=?, current_period_end=?, last_subscription_event_created=?, updated_at=NOW()
                    WHERE id=? AND COALESCE(last_subscription_event_created,0) <= ?
                    """, entitled ? "PRO" : "FREE", status, customer, subscriptionId,
                    periodEndTimestamp, eventCreated, tenantId, eventCreated);
            } else if (subscriptionId != null) {
                jdbc.update("""
                    UPDATE tenants SET plan=?, subscription_status=?, stripe_customer_id=COALESCE(?,stripe_customer_id),
                      stripe_subscription_id=?, current_period_end=?, last_subscription_event_created=?, updated_at=NOW()
                    WHERE stripe_subscription_id=? AND COALESCE(last_subscription_event_created,0) <= ?
                    """, entitled ? "PRO" : "FREE", status, customer, subscriptionId,
                    periodEndTimestamp, eventCreated, subscriptionId, eventCreated);
            }
            return;
        }

        if ("invoice.payment_failed".equals(eventType)) {
            String customer = text(object, "customer");
            String subscriptionId = text(object, "subscription");
            if (customer != null) jdbc.update("""
                UPDATE tenants SET plan='FREE', subscription_status='past_due',
                  last_subscription_event_created=?, updated_at=NOW()
                WHERE stripe_customer_id=? AND COALESCE(last_subscription_event_created,0) <= ?
                  AND (? IS NULL OR stripe_subscription_id=?)
                """, eventCreated, customer, eventCreated, subscriptionId, subscriptionId);
        }
    }

    private JsonNode stripePost(String path, MultiValueMap<String, String> form) {
        try {
            String body = http.post().uri(URI.create(STRIPE_API + path)).headers(h -> h.setBasicAuth(secretKey, ""))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(String.class);
            return mapper.readTree(body);
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            String message = "Stripe request failed";
            try { JsonNode error = mapper.readTree(ex.getResponseBodyAsString()).path("error"); message = error.path("message").asText(message); } catch (Exception ignored) {}
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
        } catch (Exception ex) {
            if (ex instanceof ResponseStatusException rse) throw rse;
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not contact Stripe");
        }
    }

    private void verifySignature(String payload, String header) {
        if (webhookSecret == null || webhookSecret.isBlank())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stripe webhook is not configured");
        if (header == null || header.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing Stripe signature");
        String timestamp = null;
        java.util.List<String> signatures = new java.util.ArrayList<>();
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) continue;
            if ("t".equals(pair[0])) timestamp = pair[1];
            if ("v1".equals(pair[0])) signatures.add(pair[1]);
        }
        try {
            long epoch = Long.parseLong(timestamp);
            if (Math.abs(Instant.now().getEpochSecond() - epoch) > 300) throw new IllegalArgumentException("stale");
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String signed = timestamp + "." + payload;
            String actual = HexFormat.of().formatHex(mac.doFinal(signed.getBytes(StandardCharsets.UTF_8)));
            boolean valid = signatures.stream().anyMatch(candidate -> MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8), candidate.getBytes(StandardCharsets.UTF_8)));
            if (!valid) throw new IllegalArgumentException("signature");
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Stripe webhook signature");
        }
    }

    private boolean configured() {
        return secretKey != null && secretKey.startsWith("sk_test_")
            && webhookSecret != null && webhookSecret.startsWith("whsec_")
            && proPriceId != null && proPriceId.startsWith("price_");
    }
    private void requireCheckoutConfigured() {
        if (!configured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
            "Stripe test mode is not fully configured. Set a sk_test_ key, webhook secret, and recurring PRO price ID.");
    }
    private String requiredText(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null || value.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Stripe did not return a " + field);
        return value;
    }
    private static String text(JsonNode node, String field) { JsonNode value = node.path(field); return value.isMissingNode() || value.isNull() ? null : value.asText(null); }
    private static UUID uuid(String value) { try { return value == null ? null : UUID.fromString(value); } catch (IllegalArgumentException ex) { return null; } }
}
