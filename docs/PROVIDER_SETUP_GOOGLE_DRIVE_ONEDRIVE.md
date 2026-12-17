# Google Drive and OneDrive

The API receives one PDF per request. The signed-in vendor selects files in a browser picker. The browser downloads each selected PDF with delegated access and sends its bytes to the API with the application's JWT. Provider tokens stay in memory in the browser. The server never fetches arbitrary file URLs or needs a cloud account password.

## Diagnose a local-only screen

Sign in as a vendor or admin and inspect `GET /api/cloud-sources` in the browser network panel. Do not paste tokens or responses into public tickets.

| Result | Next step |
| --- | --- |
| No request | Check that the React build calls this route and includes the picker components. |
| 401 or 403 | Refresh the app login or use a vendor or admin account. |
| Browser blocks the request | Check the API base URL and exact React origin in `INVOICE_CORS_ALLOWED_ORIGINS`. |
| `enabled=false` | Read `problems` for missing or malformed environment values. Configure that provider and restart the backend. |
| `enabled=true` | Use `browserConfig` for the picker. Check popup blocking, allowed origins, redirect URIs, permissions and test users. |

The older status values remain for compatibility. Both `CONFIGURED_NOT_LIVE_TESTED` and `LIVE_TESTED` are enabled. Configuration proves only that the expected settings exist. It cannot prove the vendor can log in. A deployment that already configures OAuth in React can upload selected bytes without duplicating picker variables in the API.

## Google Drive

1. In Google Cloud enable the Picker API and Drive API. Configure the OAuth consent screen and add test users while in testing.
2. Create an OAuth web client. Register the **React origin** including scheme and port, without a path. Set `INVOICE_GOOGLE_CLIENT_ID` to the web client ID and `INVOICE_GOOGLE_APP_ID` to the numeric project number.
3. Create a separate browser key restricted to the Picker and Drive APIs and authorized website referrers. Follow Google's [Picker setup](https://developers.google.com/workspace/drive/picker/guides/web-picker) for the Picker frame referrer. Set `INVOICE_GOOGLE_API_KEY`. The API returns this public browser key to authorized clients. Never use the Gemini key.
4. Use the `drive.file` scope, PDF filter and multiselect. Download selected files with the Drive API using `files.get` and `alt=media`.

## OneDrive

1. Create a Microsoft Entra **single-page application** registration with the exact React redirect URL. Use MSAL and authorization code with PKCE. Supply `INVOICE_ONEDRIVE_CLIENT_ID`. No client secret goes in the browser.
2. Choose one supported account type per installation.
   - `INVOICE_ONEDRIVE_ACCOUNT_TYPE=PERSONAL` uses a consumer registration with delegated read access. The API supplies the consumers authority and personal picker URL.
   - `INVOICE_ONEDRIVE_ACCOUNT_TYPE=WORK_OR_SCHOOL` needs a matching organization registration, `INVOICE_ONEDRIVE_TENANT_ID` and `INVOICE_ONEDRIVE_SHAREPOINT_BASE_URL=https://TENANT-my.sharepoint.com`. Request delegated read access to the user's own files. Some organizations require administrator consent.
3. Follow the [OneDrive File Picker v8 guide](https://learn.microsoft.com/onedrive/developer/controls/file-pickers/) for resource-specific permissions, messaging and download. Validate the popup window, exact expected origin and channel before exchanging messages. Never forward a token to an arbitrary origin.

## Verify both providers

Use a different synthetic PDF for each test. Open a batch with `{"source":"GOOGLE_DRIVE"}` or `{"source":"ONEDRIVE"}`. Upload the downloaded PDF as multipart field `file` to `POST /api/batches/{id}/files`. If the optional `source` field is included, it must match the batch. A successful request returns 202. Verify the stored SHA-256 and preview the original. Cancel a picker, deny access and retry a failed download. Exact duplicate bytes by the same vendor return 422 across all sources.
