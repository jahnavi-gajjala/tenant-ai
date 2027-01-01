# TenantBot v6.1 — Multi-tenant AI Support Bot

TenantBot is a Java/Spring Boot MVP for building document-grounded support assistants. Each workspace has its own users, widget API key, uploaded documents, vector chunks, chat history, monthly usage, and request-rate counters. Retrieval queries are explicitly scoped by `tenant_id`.

## Current features

- Workspace registration and login with BCrypt password hashing.
- Server-side dashboard sessions stored as SHA-256 token hashes; HttpOnly session cookie; no-store responses for authenticated workspace routes and Origin checks on browser state-changing requests.
- One public widget API key per workspace; only its SHA-256 hash is stored. The dashboard keeps the plaintext key in session storage for the current browser tab, and users can rotate it if lost.
- Authenticated widget-key rotation; the old key is invalidated immediately.
- PDF and TXT ingestion, text chunking, embeddings, and pgvector storage.
- Plan-based document allowance: FREE (1 document), PRO (up to 25 documents), with tenant-row locking to prevent concurrent upload limit bypass.
- Tenant-scoped document deletion and recent conversation history (latest 50).
- Upload validation for file size, extracted text size, chunk count, and sanitized display filenames.
- Tenant-filtered cosine-similarity retrieval and a low-confidence "I don't know" response.
- Monthly question allowances: FREE (100) and PRO (5,000); atomic quota reservations. Failed downstream AI/database requests release their reservation against the exact month bucket originally reserved.
- Unit tests for chunking and failed-request quota-release behavior.
- PostgreSQL-backed per-tenant chat rate limiting (default 30 requests per minute).
- Configurable CORS origin patterns through `APP_CORS_ALLOWED_ORIGIN_PATTERNS`; use a comma-separated allowlist for deployed widget/customer domains.
- Stripe test-mode subscription checkout and customer billing portal.
- Signed Stripe webhook verification, event-id idempotency, and subscription-driven FREE/PRO plan changes. Subscription lifecycle updates are guarded by Stripe event creation time so older, out-of-order events do not overwrite newer state.
- Browser dashboard for document upload/listing, usage counts, and chat testing.
- Vanilla JavaScript embeddable chat widget.
- Docker Compose PostgreSQL + pgvector database.

## Stack

- Java 21, Spring Boot 3.4
- PostgreSQL 16 + pgvector
- Gemini API (through its OpenAI-compatible embeddings and chat-completions endpoints)
- PDFBox for PDF text extraction
- Plain HTML/CSS/JavaScript dashboard and widget

## Run locally

Short version for Docker + VS Code: see [RUN_WITH_DOCKER_VSCODE.md](RUN_WITH_DOCKER_VSCODE.md).

Prerequisites: Java 21 and Docker for the all-in-one Compose route; Maven is additionally required for running the backend directly. The default database credentials are for local development only.

1. Copy `.env.example` to `.env` and set `AI_API_KEY` (and Stripe test values only if you want to test billing).
2. Start the full stack:
   ```bash
   docker compose up --build
   ```
   This starts PostgreSQL + pgvector and the Spring Boot app. Open [http://localhost:8080](http://localhost:8080).
3. Alternatively, run only the database with `docker compose up -d postgres`, then start the backend from `backend/` with `mvn spring-boot:run` (Java 21 and Maven required).
4. Register a workspace and sign in.
5. Save the widget API key shown after registration. You can generate a replacement from the dashboard if you lose it.
6. Upload PDF/TXT documents and test questions in the playground.

The database schema is initialized automatically on startup. The embedding model must return 1536 dimensions because the current vector column is `VECTOR(1536)`.

## API

| Method | Endpoint | Purpose | Auth |
|---|---|---|---|
| POST | `/api/v1/auth/register` | Create workspace and owner account | Public |
| POST | `/api/v1/auth/login` | Create dashboard session | Public |
| GET | `/api/v1/auth/me` | Current dashboard profile | Session cookie |
| POST | `/api/v1/auth/logout` | End dashboard session | Session cookie |
| POST | `/api/v1/auth/widget-key/rotate` | Replace widget API key | Session cookie |
| GET | `/api/v1/billing/status` | Current plan and billing status | Session cookie |
| POST | `/api/v1/billing/checkout` | Create Stripe PRO checkout session | Session cookie |
| POST | `/api/v1/billing/portal` | Open Stripe customer portal | Session cookie |
| POST | `/api/v1/webhooks/stripe` | Receive signed Stripe events | Stripe signature |
| POST | `/api/v1/documents` | Upload PDF/TXT (`multipart` field `file`) | Session cookie |
| GET | `/api/v1/documents` | List workspace documents | Session cookie |
| DELETE | `/api/v1/documents/{documentId}` | Delete a workspace document and its vectors | Session cookie |
| GET | `/api/v1/dashboard/chat-history` | Latest 50 workspace conversations | Session cookie |
| GET | `/api/v1/dashboard/summary` | Document, chunk, question and usage counts | Session cookie |
| POST | `/api/v1/dashboard/ask` | Dashboard playground question (`{"question":"..."}`), counts toward the monthly limit | Session cookie |
| POST | `/api/v1/chat` | Ask a question (`{"question":"..."}`) | `X-API-Key` |
| GET | `/actuator/health` | Health check | Public |

Example registration:
```bash
curl -i -X POST http://localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"name":"Acme Support","email":"admin@example.com","password":"a-strong-password"}'
```

Example chat:
```bash
curl -X POST http://localhost:8080/api/v1/chat \
  -H 'Content-Type: application/json' \
  -H 'X-API-Key: tb_live_YOUR_KEY' \
  -d '{"question":"What is your refund policy?"}'
```

## Embed the widget

The backend serves the widget at `/tenantbot-widget.js`. Add this to your site (replace the backend host and key):

```html
<script
  src="https://YOUR_BACKEND/tenantbot-widget.js"
  data-api-url="https://YOUR_BACKEND"
  data-api-key="YOUR_WIDGET_KEY">
</script>
```

If you rotate the key, update the key in this snippet wherever the widget is installed. The previous key stops working immediately.

## Stripe test-mode setup

Billing is deliberately restricted to Stripe test keys (`sk_test_...`) in this MVP.

1. In the Stripe Dashboard, switch to **Test mode**.
2. Create a product named **TenantBot PRO** and a recurring monthly price. Copy its `price_...` ID.
3. Set these server environment variables (never commit real values):
   - `STRIPE_SECRET_KEY=sk_test_...`
   - `STRIPE_PRO_PRICE_ID=price_...`
   - `APP_BASE_URL=http://localhost:8080` (use your deployed HTTPS URL in production)
4. Install and sign in to the Stripe CLI, then forward webhooks:
   ```bash
   stripe listen --forward-to localhost:8080/api/v1/webhooks/stripe
   ```
   Copy the printed `whsec_...` value into `STRIPE_WEBHOOK_SECRET` and restart the app.
5. In the Stripe CLI or Dashboard webhook configuration, enable these events:
   - `checkout.session.completed`
   - `customer.subscription.created`
   - `customer.subscription.updated`
   - `customer.subscription.deleted`
   - `invoice.payment_failed`
6. Register a workspace, click **Upgrade to PRO**, and use a Stripe test card such as `4242 4242 4242 4242` with any future expiry and any CVC.
7. After Stripe sends the subscription event, the workspace changes to PRO. Use **Manage subscription** to open the Stripe customer portal.

Stripe is the billing source of truth. A successful checkout redirect alone does not grant PRO; the verified subscription webhook must report `active` or `trialing`. Webhook event IDs are stored to make retries idempotent. For production, configure the live key path intentionally, secure webhook secrets, and test all subscription lifecycle events before enabling live payments.

## Configuration

See `.env.example`. Important variables include `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `AI_API_KEY`, `AI_BASE_URL`, `AI_CHAT_MODEL`, `AI_EMBEDDING_MODEL`, `RAG_MIN_SIMILARITY`, `RAG_TOP_K`, `APP_COOKIE_SECURE`, `APP_SESSION_DAYS`, `CHAT_RATE_LIMIT_PER_MINUTE`, `APP_CORS_ALLOWED_ORIGIN_PATTERNS`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `STRIPE_PRO_PRICE_ID`, and `APP_BASE_URL`.

For deployment, set `APP_COOKIE_SECURE=true` and set `APP_CORS_ALLOWED_ORIGIN_PATTERNS` to exact trusted origins, for example `https://support.example.com,https://www.example.com`. The default `*` is for local development only; do not leave it in a public deployment.

## Verification status

The source archive has been reviewed and extended, but a complete Maven build, PostgreSQL/pgvector integration run, AI-provider test, Stripe CLI test, and deployed-browser test must be run in an environment with Java 21, Maven, Docker, an AI API key, and Stripe test credentials. Do not describe this repository as production-certified until those checks pass.

## MVP limitations — not production-ready

- The dashboard currently has one owner per workspace; team invitations and role management are not implemented.
- FREE workspaces can store 1 document; PRO workspaces can store up to 25. Document deletion is available in the dashboard. The current limits are fixed in code and should become plan configuration before offering additional tiers.
- The widget key is a public browser credential. The dashboard stores it in session storage only for the current tab and associates it with the signed-in tenant. Use tenant-specific allowed domains, a separate key table with multiple active/revoked keys, and stricter abuse controls before production.
- The chat rate limiter uses fixed one-minute windows. It is tenant-wide, not per IP or per end-user; old counter rows need scheduled cleanup.
- CORS origin patterns are configurable, but there is no self-service per-tenant domain-verification/allowlist UI. Configure trusted origins at deployment level.
- Stripe test-mode checkout is implemented, but it has not yet been exercised against a live Stripe test account in this environment. The app intentionally rejects live secret keys for this MVP. Event timestamp guards handle older events; full subscription lifecycle behavior still requires Stripe test-mode verification.
- The application attempts to release a monthly question reservation when embedding, retrieval, answer generation, or chat-history persistence fails. A process crash between reservation and release can still leave a consumed slot; a durable reservation ledger would be needed to eliminate that edge case.
- Password reset, email verification, audit log, and background ingestion are not implemented yet.
- PDF/TXT only; DOCX, OCR for scanned PDFs, and bulk document operations are not implemented.
- Similarity threshold is a starting value, not a calibrated confidence score. Evaluate with representative answerable and unanswerable questions.
- Configure HTTPS and `APP_COOKIE_SECURE=true` in production. The session filter checks the Origin header for browser state-changing requests, but this is not a substitute for a full CSRF/security review. Add tenant-specific widget domain allowlisting, per-IP abuse controls, observability, backups, prompt-injection tests, and a security review before deployment.

## Next milestones

1. Run the automated test suite and Maven package build (`cd backend && mvn verify`).
2. Add/run PostgreSQL/pgvector integration tests for tenant isolation, document deletion, quota limits, and rate limits.
3. Verify AI-provider ingestion and chat using representative answerable and unanswerable questions.
4. Verify Stripe checkout, portal, webhook signatures, retries, cancellation, and failed payments in test mode.
5. Before production: implement verified email/password reset, tenant domain allowlisting, a full CSRF/security review, per-IP abuse controls, scheduled cleanup, backups, monitoring, and a security review.
6. Deploy with Docker and managed PostgreSQL only after the above checks pass.
