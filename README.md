# Invoice Process

[![Backend tests](https://github.com/qasimmirza2110/Invoice-Process/actions/workflows/backend.yml/badge.svg?branch=main)](https://github.com/qasimmirza2110/Invoice-Process/actions/workflows/backend.yml)

Invoice Process takes a batch of PDFs from upload to approval. Vendors submit up to 100 invoices at a time. Gemini extracts the first version, reviewers correct the fields, and an administrator decides on a specific version. The original PDF, earlier values and decision history stay available for comparison.

[Live health check](https://invoice-process.onrender.com/api/health) · [OpenAPI](docs/openapi.yaml) · [Postman](postman/Invoice-Process.postman_collection.json) · [Cloud pickers](docs/PROVIDER_SETUP_GOOGLE_DRIVE_ONEDRIVE.md) · [Deployment guide](docs/RENDER_DEPLOYMENT.md)

## Live API

| Component | Current deployment |
| --- | --- |
| API base URL | `https://invoice-process.onrender.com/api` |
| Hosting | One Docker web service on Render Free, deployed from `main` |
| Application | Java 8 language and API target, JDK 17 build and runtime, Spring Boot 2.7.18 |
| Authentication | Spring Security, 30-minute JWT bearer tokens, role and invoice access checks |
| Persistence | Neon Free, PostgreSQL 17, Spring Data JPA and a durable extraction queue |
| Original PDFs | Private S3-compatible object storage on Neon |
| Extraction | `gemini-3.5-flash-lite`, configured for up to 10 request starts per minute |

The public endpoint below checks whether the API responds. The root URL has no web interface. The first request after an idle period can take a few minutes while Render starts the service.

```sh
curl -fsS https://invoice-process.onrender.com/api/health
```

Expected response is `{"status":"UP"}`. To check the database and queue, sign in as an administrator and open `GET /api/admin/queue/status`. Render Free can pause background work during idle periods. PostgreSQL keeps pending jobs until the service wakes.

## How an invoice moves through the system

```mermaid
flowchart TD
    A[Vendor uploads PDF] --> B[Queued]
    B --> C[Processing]
    C -->|Temporary failure or quota wait| B
    C -->|Extracted fields saved as V1| D[Needs review]
    C -->|Permanent failure| F[Failed]
    F -->|Admin requeues| B
    D -->|Reviewer submits version| E[Pending approval]
    E -->|Send back| D
    E --> G[Approved]
    E --> H[Rejected]
    G -.->|Admin reopens with reason| D
    H -.->|Admin reopens with reason| D
```

- **Vendor** creates a batch from one source and can view their own uploads and progress.
- **Admin** assigns an eligible reviewer by category. This can happen while extraction is still running. Once a version is submitted, the admin compares it with the PDF and approves, rejects or returns it with an optional note.
- **Reviewer** sees assigned invoices. Each edit that changes data creates a new version. An unchanged save preserves the current version. A stale edit returns HTTP 409 so the reviewer can reload before saving.

**Example** A reviewer corrects the tax amount on V1 and saves V2. The admin sends V2 back with a note about a missing line. The reviewer adds the line, saves V3 and resubmits it. The approval records V3. V1 and V2 remain available through the version history.

The React client lives separately. Local uploads use the file input. Google Drive and OneDrive require browser picker configuration and provider authorization. The browser downloads each selected PDF and uploads its bytes to the API. Provider tokens stay in the browser. Check `GET /api/cloud-sources` before enabling either picker.

## Run locally

Use JDK 17 to compile against Java 8 APIs, PostgreSQL with `psql` and the included Maven wrapper. On Windows replace `./mvnw` with `mvnw.cmd`.

### 1. Create a development database

Run the following from the project root for a **new local installation**. For an existing deployment, follow the [upgrade guide](docs/RENDER_DEPLOYMENT.md).

```sh
createdb -h localhost -U postgres invoice_process_local_demo_db
psql -X -v ON_ERROR_STOP=1 -h localhost -U postgres -d invoice_process_local_demo_db -f docs/sql/invoice-process-bootstrap-schema.sql
```

### 2. Configure the process

Use your IDE's run configuration or your shell. [The environment example](.env.example) lists variable names. Spring does not load a local `.env` file automatically.

| Setting | Local behavior |
| --- | --- |
| `INVOICE_DB_USERNAME`, `INVOICE_DB_PASSWORD` | Supply the credentials for the local database. The default user is `postgres`. |
| `INVOICE_BOOTSTRAP_ADMIN_EMAIL`, `INVOICE_BOOTSTRAP_ADMIN_PASSWORD` | Set once to create the first admin. Use at least 12 characters within 72 UTF-8 bytes. Remove both after the first successful login. |
| `INVOICE_JWT_SECRET` | Local development generates a temporary signing key if omitted. A restart then invalidates existing tokens. |
| `GEMINI_API_KEY` | Leave unset to test intake without sending documents. Adding the key starts eligible jobs, including any backlog. |
| `INVOICE_CORS_ALLOWED_ORIGINS` | Supply exact browser origins when React runs on another origin. |

Keep keys, passwords, database exports and client PDFs out of Git. Review [Google's data terms](https://ai.google.dev/gemini-api/terms) and the client's agreement before enabling extraction. Use synthetic or fully redacted files for unpaid Gemini services.

### 3. Start the API

```sh
./mvnw test
./mvnw spring-boot:run
```

From another terminal, run `curl -fsS http://127.0.0.1:8088/api/health`. Expect `{"status":"UP"}`. This checks the web server. Test database access by signing in and opening the intake board.

## API walkthrough

Sign in with `POST /api/auth/login`. Send the returned token as `Authorization: Bearer <accessToken>` on authenticated requests. Create vendor and reviewer accounts and configure reviewer categories as an admin before trying the full workflow.

| Step | Request | Expected result |
| --- | --- | --- |
| Create batch | `POST /api/batches` with `{"source":"LOCAL","label":"December"}` | HTTP 201 and the batch ID. Other sources are `GOOGLE_DRIVE` and `ONEDRIVE`. |
| Add a PDF | `POST /api/batches/{id}/files` with multipart field `file` | HTTP 202 when stored and queued. Send files sequentially to preserve selection order. |
| Close and track | `POST /api/batches/{id}/close`, then `GET /api/batches/{id}` | Closing prevents new uploads. Extraction can start before closing. |
| Assign | `GET /api/admin/intake`, then `POST /api/admin/assignments` with `{"invoiceIds":[42],"reviewerId":7}` | Reviewer assigned when the category matches. Extraction requires no manual ID list. |
| Review | `GET /api/invoices/{id}` and `GET /api/invoices/{id}/document` | Current fields and the original PDF. |
| Correct | `PUT /api/invoices/{id}` with `baseVersion`, corrected fields and all line items | A changed invoice creates a new snapshot in `GET /api/invoices/{id}/versions`. |
| Submit | `POST /api/invoices/{id}/submit` with `{"version":2}` | The submitted version awaits an admin decision. |
| Decide | `POST /api/invoices/{id}/approve`, `/reject` or `/send-back` | Approval and rejection require the submitted version. Reopening or requeuing requires a reason. |

Each batch accepts up to **100 PDFs**, up to **10 MB per file**. Use `GET /api/cloud-sources` to check picker configuration. The [provider guide](docs/PROVIDER_SETUP_GOOGLE_DRIVE_ONEDRIVE.md) covers OAuth registration, browser settings and troubleshooting.

### Try a local batch

Use a disposable vendor account, put its short-lived bearer token in the shell variable `ACCESS_TOKEN` and keep it out of logs. The following commands use the local API and a synthetic PDF.

```sh
API=http://127.0.0.1:8088/api
curl -fsS -X POST "$API/batches" \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"source":"LOCAL","label":"Demo batch"}'

# Use the id returned above.
BATCH_ID=42
curl -fsS "$API/batches/$BATCH_ID/files" \
  -H "Authorization: Bearer $ACCESS_TOKEN" -F "file=@demo.pdf"
curl -fsS -X POST "$API/batches/$BATCH_ID/close" \
  -H "Authorization: Bearer $ACCESS_TOKEN"
curl -fsS "$API/batches/$BATCH_ID" -H "Authorization: Bearer $ACCESS_TOKEN"
```

## Queue and rate limits

The worker claims the oldest eligible job by acceptance time and invoice ID. PostgreSQL locks the job and records the quota reservation in a short transaction. The transaction finishes before Gemini receives the PDF. A separate transaction saves the result or schedules a retry.

| Variable | Default | Purpose |
| --- | --- | --- |
| `GEMINI_MODEL` | `gemini-3.5-flash-lite` | Model used for PDF extraction |
| `GEMINI_LIMIT_RPM` | `10` | Maximum request starts per minute. Set this to the [current project limit](https://ai.google.dev/gemini-api/docs/rate-limits). |
| `GEMINI_LIMIT_TPM`, `GEMINI_LIMIT_RPD` | Unset | Optional local limits for tokens per minute and requests per day. Google still enforces provider limits. |

At 10 RPM, calls start at least six seconds apart. Allow about ten minutes or longer for 100 files. Provider latency, retries and Render Free sleep can extend this. Queued rows survive a restart. An interrupted job can require a second provider call after recovery.

### When a batch is waiting

1. Check `GET /api/admin/queue/status` as an admin. Read `workerState`, `idleReason`, `resumeAt` and `lastExtractionError`.
2. Check `automaticExtraction` on the batch. New clients omit the legacy `freeTierProcessingConsent` field. An explicit false still places a batch on hold. The upgrade preserves historical opt-outs.
3. An HTTP 429 response defers work without spending the invoice retry allowance. A daily quota pause resets at midnight Pacific time. The worker recovers stale claims after ten minutes while the service is running.

## Tests and deployment

`./mvnw test` runs the offline suite. For integration tests create a **disposable** database named `Actify-Internship-Invoice-Process_test_db` on localhost port 5432. Set `INVOICE_TEST_DB_USERNAME` and `INVOICE_TEST_DB_PASSWORD` and run the following.

```sh
./mvnw clean verify -Ppgtest
docker build -t invoice-process:local .
```

The PostgreSQL tests use generated PDFs, a mocked extractor and temporary document storage. The bulk test advances a simulated clock. The [CI workflow](.github/workflows/backend.yml) runs on pushes and pull requests. It runs the API and PostgreSQL tests, checks that running the migration twice preserves earlier batch choices, and builds the Docker image without publishing it.

**Release order** — verify the branch in CI, create a recovery branch in Neon, rehearse the migration, apply the reviewed SQL and then promote the tested revision to `main`. Render starts a deployment on each code push to `main`. Verify health, startup logs, private storage and queue counts after rollout.

For deployment, follow [Render and Neon](docs/RENDER_DEPLOYMENT.md). The [bootstrap schema](docs/sql/invoice-process-bootstrap-schema.sql) is for empty databases. Existing workflow databases use [automatic-extraction.sql](docs/sql/automatic-extraction.sql). Keep both the database and the original PDFs recoverable.

## Code guide

| Start here | Responsibility |
| --- | --- |
| [BatchIntakeService](src/main/java/com/actify/invoice/intake/BatchIntakeService.java) | Upload validation, duplicate checks, storage and queue creation |
| [ExtractionWorker](src/main/java/com/actify/invoice/queue/ExtractionWorker.java) and [GeminiQuotaGuard](src/main/java/com/actify/invoice/quota/GeminiQuotaGuard.java) | Job processing, quota checks and retries |
| [GeminiInvoiceExtractor](src/main/java/com/actify/invoice/llm/GeminiInvoiceExtractor.java) and [prompts](src/main/resources/prompts) | PDF requests, extraction instructions and structured response schema |
| [Review services](src/main/java/com/actify/invoice/review) and [versioning](src/main/java/com/actify/invoice/versioning) | Assignment, snapshots, submission and decisions |
| [Security](src/main/java/com/actify/invoice/security) | Bearer token validation, route rules and invoice access |
| [Integration tests](src/test/java/com/actify/invoice/pgtest) | Executable examples of bulk uploads, corrections and approvals |
