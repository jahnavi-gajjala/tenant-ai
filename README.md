# TenantBot — Multi-Tenant RAG Support Platform

**A Java + Spring Boot application for building document-grounded AI support assistants, with tenant-scoped vector retrieval.**

TenantBot is a portfolio MVP exploring a practical LLM product: customer workspaces upload their own knowledge documents, embeddings are stored in PostgreSQL/pgvector, and an assistant answers questions using retrieved context.

> **Status:** The project owner has confirmed the Docker Compose application runs locally. The source code is now published directly in this repository. A full clean-environment CI, integration, AI evaluation and security test matrix has not yet been documented as passing. This is an MVP, not production-certified software.

## What it demonstrates

- **Multi-tenant backend design:** workspace registration and login; tenant-specific documents, chunks, chat history and usage.
- **RAG pipeline:** PDF/TXT ingestion → text chunking → embeddings → pgvector similarity search → context-grounded answer.
- **Tenant-scoped retrieval:** similarity queries filter by `tenant_id` so one workspace's chunks are not intentionally included in another workspace's retrieval.
- **Grounded-answer fallback:** low-similarity retrieval returns an "I don't know" response instead of treating weak matches as reliable context.
- **Authentication:** BCrypt password hashing, hashed server-side session tokens and HttpOnly cookies.
- **Usage controls:** FREE/PRO document and monthly question limits, quota reservation logic and per-tenant request rate limiting.
- **Embeddable widget:** vanilla JavaScript widget authenticated with a workspace API key, plus dashboard key rotation.
- **Billing workflow:** Stripe test-mode checkout and customer portal; signed webhook verification and event idempotency.
- **Dashboard:** document management, usage summary and chat playground.

## Architecture

```text
Customer site
    |
    v
TenantBot JavaScript widget
    |  X-API-Key
    v
Spring Boot REST API
    |-----------------------> Gemini-compatible chat + embedding API
    |
    +-----------------------> PostgreSQL 16 + pgvector
                                workspaces / users / sessions
                                documents / tenant-tagged chunks
                                conversations / usage / billing events
```

**Request path:** validate widget key → resolve workspace → embed question → retrieve only that workspace's chunks → apply similarity threshold → generate grounded response → record conversation and usage.

## Technology

| Layer | Stack |
|---|---|
| Backend | Java 21, Spring Boot 3.4 |
| Database | PostgreSQL 16, pgvector |
| AI | Gemini API via OpenAI-compatible endpoints |
| Document processing | Apache PDFBox, text chunking |
| Frontend | HTML, CSS, vanilla JavaScript |
| Payments | Stripe test mode |
| Local runtime | Docker, Docker Compose |
| Tests | JUnit unit tests |

## Run locally

**Prerequisites:** Docker Desktop / Docker Engine with Compose and a Gemini API key.

1. Clone the repository:
   ```bash
   git clone https://github.com/jahnavi-gajjala/tenant-ai.git
   cd tenant-ai
   ```
2. Copy `.env.example` to `.env` and set `AI_API_KEY`. Add Stripe test credentials only if you want to test billing. Never commit the real `.env`.
3. Start the stack:
   ```bash
   docker compose up --build
   ```
4. Open [http://localhost:8080](http://localhost:8080), register a workspace, upload a PDF/TXT document and test a question in the dashboard playground.

For Windows + VS Code steps, see [RUN_WITH_DOCKER_VSCODE.md](RUN_WITH_DOCKER_VSCODE.md).

## API highlights

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/v1/auth/register` | Create a workspace |
| POST | `/api/v1/auth/login` | Sign in |
| POST | `/api/v1/documents` | Upload PDF/TXT |
| GET | `/api/v1/documents` | List workspace documents |
| DELETE | `/api/v1/documents/{documentId}` | Delete document and vectors |
| POST | `/api/v1/chat` | Widget chat (requires `X-API-Key`) |
| GET | `/api/v1/dashboard/summary` | Workspace usage summary |
| POST | `/api/v1/billing/checkout` | Start Stripe test checkout |
| POST | `/api/v1/webhooks/stripe` | Handle signed Stripe events |
| GET | `/actuator/health` | Health check |

See the backend controllers for the complete API contract and request models.

## Engineering choices

- **Tenant filter is part of retrieval:** vector similarity alone is not an authorization boundary; retrieval also filters by workspace.
- **Credentials are hashed at rest:** session tokens and widget API keys are stored as hashes.
- **Quota updates consider concurrency:** document checks use tenant-row locking and monthly question limits use atomic reservations.
- **Billing events are verified and idempotent:** Stripe signatures are checked and event IDs prevent duplicate processing.
- **Weak retrieval is not presented as certainty:** a configurable similarity threshold triggers the fallback response.

## Verification and honest limitations

The project owner has confirmed local Docker startup. The repository includes unit tests for chunking, RAG fallback and usage-reservation release. The GitHub Actions archive-extraction workflow completed successfully and published the source tree. The following still need explicit verification in CI or a clean environment: full Maven build, PostgreSQL/pgvector integration tests, cross-tenant isolation tests, AI-provider evaluation, Stripe test-mode lifecycle tests and deployed-browser testing.

Known MVP gaps:
- PDF and TXT only; no DOCX, OCR or bulk ingestion.
- One workspace owner; no team roles/invitations.
- No email verification or password reset.
- No self-service per-tenant widget domain verification; CORS is configured at deployment level.
- Rate limiting is tenant-wide rather than per IP/end user.
- Similarity threshold is not a calibrated confidence score.
- Production use requires HTTPS, secure cookie configuration, CSRF/security review, monitoring, backups, abuse controls and prompt-injection testing.

Do not use real customer data or live payment credentials until the security and operational work is completed.

## Repository structure

- `backend/` — Spring Boot API, services, persistence schema and unit tests.
- `backend/src/main/resources/static/` — dashboard UI and served widget script.
- `widget/` — standalone embeddable widget source.
- `docker-compose.yml` and `Dockerfile` — local container setup.
- `.env.example` — configuration template without live secrets.
- `.github/workflows/` — GitHub Actions workflows.
- `RELEASE_NOTES_v6.2.md` — release notes.

## Author

**Jahnavi Gajjala** · [GitHub](https://github.com/jahnavi-gajjala) · [LinkedIn](https://www.linkedin.com/in/gajjala-jahnavi-11759a354/)

*Built to demonstrate multi-tenant backend engineering, retrieval-augmented generation, vector search, API security and subscription workflows.*
