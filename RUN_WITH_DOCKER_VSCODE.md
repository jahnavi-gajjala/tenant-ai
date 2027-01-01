# Run TenantBot with Docker and VS Code

You only need **Docker Desktop** and **VS Code**. No Java or Maven install is required, because Docker builds the app for you.

## One-time setup

1. Install Docker Desktop and **start it** (wait until it says "Engine running").
2. Unzip this project. In VS Code choose **File > Open Folder** and pick the `TenantBot-v6.2` folder.
3. Open the VS Code terminal: **Terminal > New Terminal** (or press Ctrl + `).
4. Create your settings file:
   - Windows PowerShell: `copy .env.example .env`
   - Mac / Linux: `cp .env.example .env`
5. Open the new `.env` file and replace `replace_me` on the `AI_API_KEY=` line with your Gemini API key (from Google AI Studio). Save the file.
   Everything else in `.env` can stay as it is.

## Start it

```bash
docker compose up --build
```

The first run takes a few minutes while Docker downloads Java and the libraries. Wait until the log shows `Started TenantBotApplication`. Then open **http://localhost:8080**.

## Try it

1. Choose **Create account**, fill the form, and copy the widget key when it appears.
2. In **Documents**, upload a small `.txt` or `.pdf` file.
3. In **Test your assistant**, ask a question the file answers. Then ask one it cannot answer: you should get "I don't know" and the question is flagged under Recent conversations.

## Everyday commands

| What you want | Command |
|---|---|
| Stop everything | `Ctrl + C`, or `docker compose down` |
| Start again (no code changes) | `docker compose up` |
| Start after changing any code, HTML, CSS or JS | `docker compose up --build` |
| Run in the background | `docker compose up -d` |
| See the app's log | `docker compose logs -f app` |
| Delete all data and start fresh | `docker compose down -v` |

After editing `.env`, run `docker compose up -d` so the app restarts with the new values.

## If something goes wrong

| What you see | What to do |
|---|---|
| `Cannot connect to the Docker daemon` | Start Docker Desktop and wait for it to finish starting. |
| `port is already allocated` for 5432 | Another database uses that port. Add `DB_PORT=5433` to `.env` and run again. |
| `port is already allocated` for 8080 | In `docker-compose.yml` change `"8080:8080"` to `"8081:8080"` and open http://localhost:8081. |
| "AI_API_KEY is not configured" | The key in `.env` is missing, still says `replace_me`, or the file was not saved. Fix it, then `docker compose up -d`. |
| "AI provider rejected the request (HTTP 401)" | The API key is wrong. |
| "... (HTTP 429)" | The AI account has no credit left or is rate limited. |
| "... (HTTP 404)" | A model name in `.env` is wrong for your provider. |
| "Your FREE plan allows 1 document(s)" | Delete the old document first. To test with more, run: `docker compose exec postgres psql -U tenantbot -d tenantbot -c "UPDATE tenants SET plan='PRO';"` |
| Build fails | Copy the last 30 lines of the terminal output and send them to me. |

## Notes

- The embedding model must return 1536 numbers per text (the default `gemini-embedding-001` does). Other OpenAI-compatible providers work through `AI_BASE_URL` only if their embedding model also returns 1536.
- Billing (Stripe) is optional. Leave the Stripe lines in `.env` as they are to skip it.
