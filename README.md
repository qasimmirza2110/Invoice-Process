# Invoice Process

Java 8 API built with Spring Boot 2.7.18, PostgreSQL, JWT bearer authentication and Gemini. The browser supplies PDF bytes. The server stores private originals, queues extraction, validates results and tracks human decisions. The React app lives separately.

**Before uploading real invoices**, check the client's data processing agreement and [Google's terms](https://ai.google.dev/gemini-api/terms). Google instructs users of unpaid services to keep personal, confidential and sensitive data out of those services. Use synthetic or properly redacted PDFs for a free-tier demo. A configured Gemini key starts sending eligible PDFs automatically, including waiting jobs.

## Start here

- **Existing deployment** — follow [Render and Neon](docs/RENDER_DEPLOYMENT.md). Apply the additive migration before deploying this code.
- **New local database** — use JDK 17 to compile with Java 8 APIs and bytecode, PostgreSQL and the included Maven wrapper. The server listens on 127.0.0.1 port 8088 by default.
- **API** — import [OpenAPI](docs/openapi.yaml) or use the local Postman collection with disposable test accounts. [Cloud storage](docs/PROVIDER_SETUP_GOOGLE_DRIVE_ONEDRIVE.md) covers both pickers.

For a fresh local setup, configure PostgreSQL authentication for your user. Run these commands from the project root.

```sh
createdb -h localhost -U postgres invoice_process_local_demo_db
psql -X -v ON_ERROR_STOP=1 -h localhost -U postgres -d invoice_process_local_demo_db -f docs/sql/invoice-process-bootstrap-schema.sql
./mvnw test
./mvnw spring-boot:run
```

On Windows use `mvnw.cmd`. Supply process environment variables in your IDE, shell or hosting service. Spring does not load a local `.env` file. See [.env.example](.env.example) for names. Set `INVOICE_DB_USERNAME` and `INVOICE_DB_PASSWORD` as needed. For a new installation set `INVOICE_BOOTSTRAP_ADMIN_EMAIL` and `INVOICE_BOOTSTRAP_ADMIN_PASSWORD` once, then remove both. Use 12 or more characters within 72 UTF-8 bytes. Local demo uses a temporary JWT secret unless you provide one.

## Follow one invoice

1. **Admin** creates vendor and reviewer accounts, defines categories and assigns permitted categories to each reviewer.
2. **Vendor** signs in at `POST /api/auth/login` and sends `Authorization: Bearer <accessToken>` on subsequent calls. Create a batch with `POST /api/batches` and `{"source":"LOCAL","label":"December"}`. Optionally include an active `defaultCategoryCode`.
3. Upload each PDF to `POST /api/batches/{id}/files` as multipart field `file`. Send sequentially to preserve selection order. Each batch accepts up to 100 PDFs of up to 10 MB each. A 202 response means the PDF and queue entry were saved. Close the batch with `POST /api/batches/{id}/close` and follow progress at `GET /api/batches/{id}`. The worker can start before the batch closes.
4. **Admin** opens `GET /api/admin/intake`, sets a category if needed and posts `{"invoiceIds":[42],"reviewerId":7}` to `/api/admin/assignments`. IDs here identify assignments. Extraction requires no IDs.
5. **Reviewer** opens the original at `GET /api/invoices/{id}/document` and the latest data at `GET /api/invoices/{id}`. Gemini's extraction is V1. A full `PUT /api/invoices/{id}` with the current `baseVersion` creates a snapshot for each actual change. A stale save returns 409. Review the history under `/versions` and submit with `POST /api/invoices/{id}/submit` and `{"version":2}`.
6. **Admin** compares the original PDF and submitted data. Use `/approve` or `/reject` with the submitted version, or `/send-back` to return it to the reviewer. All three accept an optional `reason`. Reopening a decision or requeuing a failure still needs a reason.

## How the queue works

`BatchIntakeService` saves an invoice and extraction job together. `ExtractionWorker` asks `ExtractionJobService` for the oldest ready job by acceptance time and ID. A PostgreSQL row lock prevents double claims. `GeminiQuotaGuard` records a reservation under a shared lock. The database transaction ends before the network call. `ExtractionOutcomeService` saves the result or a retry.

- Configure `GEMINI_API_KEY`. The model defaults to `gemini-3.5-flash-lite`. Set `GEMINI_LIMIT_RPM` to your [AI Studio limit](https://ai.google.dev/gemini-api/docs/rate-limits). The default of 10 is an example. The application cannot infer your quota or billing status.
- At 10 RPM, starts are spaced at least six seconds apart. A single worker processes one PDF at a time. Budget about ten minutes or longer for 100 files. Model latency, other users of the project, quota pauses and service sleep can extend that time.
- Optional `GEMINI_LIMIT_TPM` and `GEMINI_LIMIT_RPD` set local token and daily budgets. With either omitted, Google enforces that limit. HTTP 429 defers work without spending the invoice retry allowance. Daily pauses reset at midnight Pacific time. Transient failures retry with backoff. Interrupted claims recover after ten minutes while the service is running.
- New clients omit `freeTierProcessingConsent`. Explicit false from an older client holds the batch. The server preserves previous opt-outs and records no invented consent time. Use `automaticExtraction` for the actual processing policy. Legacy empty ID arrays remain for compatibility.
- For a stuck job inspect `GET /api/admin/queue/status` as admin. Check `workerState`, `idleReason`, `resumeAt`, `lastExtractionError` and the batch policy. A missing API key leaves jobs queued.

## Tests

`./mvnw test` runs the offline suite. For the full suite create a **disposable** PostgreSQL database at localhost port 5432 named `Actify-Internship-Invoice-Process_test_db`. Set `INVOICE_TEST_DB_USERNAME` and `INVOICE_TEST_DB_PASSWORD` and run `./mvnw clean package -Ppgtest`. The test profile can change its own schema. It uses synthetic documents, a mocked extractor and local temporary storage. The bulk test advances a simulated clock.

## Where to read the code

Start with `BatchController` and `BatchIntakeService`. Follow one invoice through the queue classes above, then read `ReviewAssignmentService`, `InvoiceEditService`, `ReviewService` and `ApprovalService`. For a working example, see `BulkExtractionPgIntegrationTest` and `ReviewApprovalPgIntegrationTest`.

| Files | What to look for |
| --- | --- |
| `src/main/resources/application*.properties` | Default settings and the local and Render overrides |
| `src/main/resources/prompts/invoice-extraction.txt` and `invoice-schema.json` | The instructions and JSON fields sent with each PDF |
| `docs/openapi.yaml` and `postman/` | HTTP contracts and sample requests. Keep tokens in a private local environment. |
| `docs/sql/` | Pick the correct script for a new database or an upgrade using the deployment guide |
| `pom.xml`, `mvnw`, `mvnw.cmd` and `.mvn/` | Build dependencies, Java 8 target and Maven launcher files |
| `.github/workflows/backend.yml` and `Dockerfile` | CI runs tests with disposable PostgreSQL. Render builds the application image. |
