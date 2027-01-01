# TenantBot v6.2

Bug-fix and redesign release on top of v6.1.

## Fixes

- **Readable errors.** Spring Boot hides the message of `ResponseStatusException`, so the dashboard showed "Conflict", "Unauthorized" or "Too Many Requests" instead of the real text (duplicate email, wrong password, plan limit, monthly limit). `ApiExceptionHandler` now returns `{"error": "<message>"}` for these, for validation errors and for oversized uploads. Both security filters use the same shape.
- **Answers missing for answerable questions.** The IVFFlat index was created on an empty table (`lists=100`, default `probes=1`), which can return too few or no rows. The index is dropped; exact search over one tenant's chunks is fast at this scale and always correct.
- **Widget errors now reach the widget.** CORS ran after the API-key filter, so 401 and 429 answers had no CORS headers and the browser showed "Unable to connect". CORS is now a first-in-line filter, limited to `POST /api/v1/chat` (dashboard endpoints are no longer open to other origins).
- **Dashboard test chat no longer needs the widget key.** It uses the signed-in session (`POST /api/v1/dashboard/ask`). Before, signing in on a new browser meant rotating the key just to test.
- **Faster, sturdier uploads.** Embeddings are requested in batches of 64 instead of one HTTP call per chunk, and AI calls have timeouts.
- **Clearer AI errors.** The message includes the provider's HTTP status with a hint (401 key, 404 model, 429 credit). A key still set to `replace_me` is reported as not configured.
- **Chunker** no longer starts a chunk in the middle of a word. New unit test.
- **Docker.** `DB_PORT` is configurable (port 5432 clashes are common), containers restart automatically.

## Redesign

New look built around the product's core idea: an answer you can trace to a highlighted line in a document. Graph-paper surface, ink, highlighter yellow, notebook margin line. New landing page, dashboard and widget (Shadow DOM so host-site CSS cannot break it; shows the source file under each answer). Conversations the documents could not answer are flagged in the dashboard. Layout fixed for phones.

## Not verified here

The build environment used to prepare this release could not reach Maven Central, so `mvn test` and `docker compose up --build` were not run. Java sources were syntax-checked with `javac`, the chunking logic was executed, and the frontend and widget were exercised in a headless browser against a mocked API.
