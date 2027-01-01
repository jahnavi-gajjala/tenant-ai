# TenantBot v6.1 verification checklist

## Passed in the packaging environment

- [x] JavaScript syntax check for dashboard and both widget scripts (`node --check`).
- [x] YAML parse for Docker Compose and Spring application configuration.
- [x] XML parse for Maven `pom.xml`.
- [x] Standalone Java compile/run smoke test for Chunker blank input, chunk bounds, and invalid overlap.
- [x] Widget copies are byte-identical.
- [x] Secret scan found no live Stripe secret key or real webhook secret in the project files.
- [x] ZIP integrity check after packaging.

## Not run / requires additional tooling or infrastructure

- [ ] `mvn -B -f backend/pom.xml verify` — Maven is not installed in this environment. Java and `javac` are present, but Maven dependencies are not cached locally.
- [ ] Docker image build and `docker compose up --build` — Docker is not installed.
- [ ] PostgreSQL + pgvector integration tests and cross-tenant attack tests.
- [ ] Live AI provider document-ingestion and chat tests.
- [ ] Stripe test-mode checkout, portal, webhook signature, retry, cancellation, and failed-payment tests.
- [ ] Full browser accessibility, mobile, and end-to-end tests.
- [ ] Render deployment and production HTTPS/cookie/CORS verification.

## Local verification

```bash
cp .env.example .env
# Add your AI_API_KEY to .env. Stripe values are optional unless testing billing.

docker compose up --build
```

Open `http://localhost:8080`, register two separate workspaces, upload a different test document to each, and verify that each assistant only answers from its own documents. Also test document deletion, the FREE document limit, monthly quota accounting, failed AI-provider requests, and widget-key rotation.

For backend tests without Docker:

```bash
cd backend
mvn verify
```

## Deployment configuration reminder

Set `APP_COOKIE_SECURE=true` behind HTTPS and set `APP_CORS_ALLOWED_ORIGIN_PATTERNS` to a comma-separated list of trusted origins. Do not use `*` for a public deployment.

A successful static check is not evidence of a live database, AI provider, Stripe, browser, or production deployment test. Do not describe TenantBot as production-certified until those checks pass.
