# TenantBot v6.1 release notes

Portfolio-focused hardening and verification improvements over v6.

## Changed

- **Quota accounting:** `UsageService.reserveQuestion` now returns the exact database month bucket used for the reservation. If embedding, retrieval, answer generation, or chat-history persistence throws, `RagService` attempts to release that same reservation. The decrement is guarded against negative values, and empty usage rows are removed.
- **CORS configuration:** allowed origin patterns are now configurable through `APP_CORS_ALLOWED_ORIGIN_PATTERNS` (comma-separated). The local default remains `*` for easy widget testing; deployments should explicitly configure trusted HTTPS origins.
- **Stripe event ordering:** subscription and failed-invoice updates now record Stripe's event creation timestamp and ignore older events. Existing event-ID idempotency remains in place.
- **Database migration:** `schema.sql` adds `tenants.last_subscription_event_created` with a safe default for existing databases.
- **Tests:** added unit coverage for quota release on AI-provider failure, validation before quota reservation, and guarded usage decrement cleanup.

## Deliberate scope limits

This is a portfolio release, not a production certification. It does not add tenant-managed domain verification, per-IP/per-visitor abuse protection, email verification, password reset, durable async ingestion, or live payment enablement. Stripe remains test-mode-only.

## Verification

See [VERIFICATION_CHECKLIST.md](VERIFICATION_CHECKLIST.md) for the exact checks performed and the checks that still require Java/Maven, Docker, PostgreSQL/pgvector, external API credentials, or a browser environment.

## Frontend redesign (navy / electric blue / white)

- Rebuilt `index.html` and `styles.css`: new landing page, auth card, one-time key screen and dashboard (sidebar, stats, knowledge base, test chat, embed, billing).
- `app.js` keeps every API call; it now also hides the landing sections after sign-in and syncs the plan badges.
- Removed unverifiable marketing claims (uptime and tenant counts) and non-functional controls (fake search, theme toggle).
- Widget launcher recoloured to the brand blue.
