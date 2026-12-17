# Upgrade Invoice Process on Render and Neon

This guide assumes the live database already has the batch and review tables. Use the [bootstrap schema](sql/invoice-process-bootstrap-schema.sql) only once on a **new, empty** database. Never run the whole SQL folder on a live database.

## 1. Prepare a recovery plan

- Open the Render service and record its linked branch, last successful deploy, commit ID and current environment settings in a private location. Check whether the running commit matches the GitHub base. If it differs, compare the changes before proceeding.
- Set **Auto-Deploy** to **Off** before merging. Keep the service on the current production branch. Use a new branch and a pull request for review. Check that preview services cannot inherit production credentials.
- Check the Neon project, branch, database and direct hostname. Database names can be identical on different branches. Verify your plan's restore window. Take an encrypted database backup and separately back up the private PDF bucket. Test recovery in an isolated environment, including opening a saved PDF. A database backup alone omits the original documents.
- Keep the existing JWT secret, database credentials, bucket and prefix available for rollback. Store credentials outside the repository.

## 2. Rehearse the release

1. Run the GitHub Actions backend checks on the proposed changes. Use an isolated staging database with the old schema, synthetic invoices, a separate private bucket and staging credentials. A Neon branch cloned from production can contain actual invoices. Never connect it to a working Gemini key or the production bucket for this test.
2. Rehearse the SQL and deployment steps below on staging. Start with the API key unset. A missing key should report `GEMINI_KEY_MISSING` in `GET /api/admin/queue/status`.
3. With only synthetic data in staging, test a separate Gemini key with the actual project limits. Complete a vendor upload for each source via React. Confirm `GET /api/cloud-sources` reports the required settings. Confirm new batches omit `freeTierProcessingConsent` and return `automaticExtraction=true`. An explicit false still holds a batch.
4. Have an admin assign a reviewer in the right category. Verify the PDF, extraction V1, correction V2, stale edit rejection, submission, send-back, resubmission and approval. Try rejection on a second invoice. Check that another vendor cannot open either PDF. Restart during a test batch and verify recovery and access to originals.
5. If staging fails, fix the branch and repeat. Merge only after review. Run CI on the exact release commit and verify it matches the tested code.

## 3. Upgrade the live database

Schedule a short maintenance window. Pause uploads and edits, let current extractions finish and prevent new claims. Keep the Gemini key out of the new service environment for the first startup. Changing a Render environment setting can trigger a restart. Confirm which revision is running. Take a final backup while writes are paused.

Run these read-only checks in the Neon SQL editor on the intended branch. If any table is missing, or processing is still active, stop and investigate before changing the schema.

```sql
SELECT current_database(), current_user, to_regclass('public.upload_batches'),
       to_regclass('public.invoices'), to_regclass('public.extraction_jobs');
SELECT status, count(*) FROM public.invoices
WHERE status IN ('QUEUED', 'PROCESSING') GROUP BY status;
```

Run **only** [automatic-extraction.sql](sql/automatic-extraction.sql) as a migration role. Paste the complete script into the SQL editor or run the following with the target connection configured securely.

```sh
psql -X -v ON_ERROR_STOP=1 -f docs/sql/automatic-extraction.sql
```

The script adds missing columns inside a transaction. If the lock times out or a constraint fails, stop the release and investigate. Keep submissions paused until the updated app is ready. The old application cannot set the new flag on new batches. Check the results below.

```sql
SELECT automatic_extraction, free_tier_consent, count(*) AS batches
FROM public.upload_batches GROUP BY automatic_extraction, free_tier_consent;
SELECT b.automatic_extraction, count(*) AS waiting
FROM public.invoices i JOIN public.upload_batches b ON b.id = i.batch_id
WHERE i.status = 'QUEUED'
GROUP BY b.automatic_extraction;
```

On the first upgrade only previously opted-in batches should be eligible. Investigate unexpected counts before setting the Gemini key. Do not mass-enable older batches.

## 4. Deploy and verify

- In Render use **Manual Deploy** and select the reviewed commit. Use the Dockerfile, one instance and health path `/api/health`. Preserve the live settings below. Remove obsolete worker switches and ID lists from the new configuration.
- Confirm that the deploy is live and the revision matches. Health only checks the web server. Test login, admin intake, the authenticated queue status, picker configuration and retrieval of an existing authorized PDF. Confirm that distinct client addresses reach the login limiter.
- **Check the backlog before enabling extraction.** A key lets the worker send eligible PDFs immediately. Confirm the client's agreement permits the selected provider and data. Keep personal, confidential and sensitive data out of [unpaid Gemini services](https://ai.google.dev/gemini-api/terms). Use synthetic or fully redacted files for that demo.
- When permitted, set the key and quota, restart the tested release and verify one synthetic invoice through approval. Resume uploads gradually. Monitor errors, failed jobs, oldest queued job, quota waits and memory during the first batch. Re-enable automatic deploys only if the team wants them.

## 5. Roll back if needed

If login, PDF access, queue behavior or data checks fail, keep uploads paused. Stop new claims by removing the key and restarting, then verify no jobs are running. Use the last successful Render deploy and restore the previous configuration with extraction paused. Verify the running revision, old PDF access, counts and review history. Keep the additive database columns. The old code can hold batches created by the new code. Reconcile those jobs and any outstanding provider calls before restarting extraction. Avoid restoring a database over newer writes. For suspected corruption, recover to a separate branch and compare data and PDF checksums first.

See [Render deploys](https://render.com/docs/deploys), [rollback behavior](https://render.com/docs/rollbacks) and [Neon branching](https://neon.com/docs/introduction/branching).

## Environment

| Purpose | Values |
| --- | --- |
| Render profile | Docker sets `SPRING_PROFILES_ACTIVE=render`. Render supplies `PORT`. |
| PostgreSQL | `INVOICE_DB_URL=jdbc:postgresql://HOST:5432/DATABASE?sslmode=require`, separate `INVOICE_DB_USERNAME` and `INVOICE_DB_PASSWORD`. Prefer certificate verification with a trusted CA. Use the direct Neon endpoint and a restricted application role. |
| Database protection | Keep `INVOICE_LIVE_START_APPROVED=true` and `INVOICE_APPROVED_DATABASE=HOST:5432/DATABASE` for the existing schema guard. This checks the deployment target once at startup. Hibernate validates the schema. |
| Authentication | Set `INVOICE_JWT_SECRET` from `openssl rand -base64 32` in a trusted terminal. Keep the current secret during upgrades unless rotating deliberately. A rotation signs everyone out. Bootstrap credentials are for a fresh installation only. |
| Browser origin | Set `INVOICE_CORS_ALLOWED_ORIGINS` to exact React origins, comma separated, no trailing slash or wildcards. |
| Private object storage | Set `INVOICE_S3_ENDPOINT`, `INVOICE_S3_REGION`, `INVOICE_S3_BUCKET`, `INVOICE_S3_ACCESS_KEY_ID`, `INVOICE_S3_SECRET_ACCESS_KEY`. Maintain access to existing originals. The startup probe checks write, read, delete and anonymous denial. |
| Gemini | Set `GEMINI_API_KEY` only for permitted data. Set `GEMINI_LIMIT_RPM` to the actual project limit. Optional daily and token limits are in the README. |
| Pickers | See [Google Drive and OneDrive](PROVIDER_SETUP_GOOGLE_DRIVE_ONEDRIVE.md). |

Store secrets in Render. Never put them in React, build arguments, Postman exports, Git or logs. Use different credentials for staging. Removing the Gemini key pauses new claims after restart.

## Hosting limits

Render Free can sleep after 15 idle minutes. A sleeping JVM cannot process jobs. PostgreSQL retains the queue, and a request wakes the service. Frequent polling while awake may also keep Neon compute active. Use always-on compute for a client deadline. Monitor queue age, failed jobs, authentication errors, memory, 429s, database usage and bucket capacity. Back up the database and PDFs together and test recovery.
