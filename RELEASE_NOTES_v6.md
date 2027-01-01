# TenantBot v6 — usability and hardening update

## Added in this update

- Tenant-scoped document deletion from the dashboard.
- Recent conversation history (latest 50) in the dashboard.
- FREE/PRO document caps: 1 and 25 respectively, enforced while holding a tenant row lock.
- Upload validation for 10 MB file size, PDF/TXT type, extracted text size, chunk count, and display filename sanitization.
- Better PDF parse and AI-provider error messages.
- Origin checks for browser state-changing auth/session routes; authenticated workspace responses use `Cache-Control: no-store`.
- Session storage for the widget key, associated with the active tenant and cleared on sign-out.
- Dockerfile and full-stack Docker Compose configuration.
- GitHub Actions workflow to run Maven verification on pushes and pull requests.
- Chunker unit tests and a documented verification checklist.

## Existing capabilities retained

- Workspace signup/login and BCrypt password hashes.
- Hashed session tokens and widget API keys.
- Tenant-filtered pgvector retrieval and refusal on low similarity.
- Monthly question quotas and per-tenant request rate limiting.
- Stripe test-mode checkout, portal, signed webhooks, and event-id idempotency.
- Embeddable widget and browser dashboard.

## Known work before production

This release is a portfolio-grade MVP, not a production-certified SaaS. The environment used to prepare this archive does not include Maven or Docker, so the full Java build, PostgreSQL/pgvector integration, AI-provider flow, Stripe test checkout/webhooks, and browser end-to-end tests could not be run here.

Still required before production: email verification and password reset, tenant-specific widget domain allowlisting, per-IP abuse protection, scheduled cleanup of rate-limit/session rows, robust billing event ordering and lifecycle tests, document ingestion background jobs, monitoring/backups, and a full security review. AI request failures still consume a reserved monthly question.
