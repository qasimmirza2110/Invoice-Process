# Invoice Process

A Spring Boot API for processing invoice PDFs in batches. Vendors upload files, reviewers correct extracted fields, and administrators make decisions against a specific saved version. The original PDF stays available throughout the review.

[API reference](docs/openapi.yaml) · [Postman collection](postman/Invoice-Process.postman_collection.json) · [Google Drive and OneDrive](docs/PROVIDER_SETUP_GOOGLE_DRIVE_ONEDRIVE.md) · [Render and Neon deployment](docs/RENDER_DEPLOYMENT.md)

| Component | Implementation |
| --- | --- |
| Application | Java 8 language and API target, Spring Boot 2.7.18, Spring Security |
| Authentication | JWT bearer tokens, 30-minute lifetime, role and record-level access checks |
| Database | PostgreSQL with Spring Data JPA, version snapshots and a persistent job queue |
| Extraction | Gemini with structured JSON output and server-side validation |
| Documents | Private local folder for development, private S3-compatible storage on Render |

## How an invoice moves through the system

```mermaid
flowchart LR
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
```

- **Vendor** creates a batch from one source and can view their own uploads and progress.
- **Admin** assigns an eligible reviewer by category. This can happen while extraction is still running. Once a version is submitted, the admin compares it with the PDF and approves, rejects or returns it with an optional note.
- **Reviewer** sees assigned invoices. Each edit that changes data creates a new version. An unchanged save preserves the current version. A stale edit returns HTTP 409 so the reviewer can reload before saving.

The React client lives separately. For cloud uploads it opens the provider picker and sends the selected PDF bytes to the API. Provider access tokens stay in the browser.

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
3. A 429 response defers work without spending the invoice retry allowance. A daily quota pause resets at midnight Pacific time. The worker recovers stale claims after ten minutes while the service is running.

## Tests and deployment

`./mvnw test` runs the offline suite. For integration tests create a **disposable** database named `Actify-Internship-Invoice-Process_test_db` on localhost port 5432. Set `INVOICE_TEST_DB_USERNAME` and `INVOICE_TEST_DB_PASSWORD` and run the following.

```sh
./mvnw clean verify -Ppgtest
docker build -t invoice-process:local .
```

The PostgreSQL tests use generated PDFs, a mocked extractor and temporary document storage. The bulk test advances a simulated clock. The [CI workflow](.github/workflows/backend.yml) also checks the SQL upgrade and builds the Docker image.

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
