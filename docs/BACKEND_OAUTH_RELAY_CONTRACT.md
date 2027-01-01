# AI-BUILD Backend OAuth PKCE & Relay Service Contract

This document defines the server-side contract used by **AI-BUILD** (`com.aibuild534.app`) so end users never paste Personal Access Tokens (PATs), server URLs, API keys, or signing passwords inside the Android app.

## Security Boundary
- GitHub App Private Key, OAuth Client Secret, and webhook HMAC secret live **only** on the relay server.
- Android app authenticates via **OAuth 2.0 Authorization Code + PKCE (`S256`)** and receives a short-lived scoped relay bearer token held in memory (never written raw to logs or unencrypted files).
- Release signing keystores live **only** in GitHub Repository/Organization Secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`).
- Gemini AI generation runs through **Firebase AI Logic** with **App Check** attestation (zero client API key).

## Auth Endpoints

### `GET /v1/auth/github/start`
Starts the browser OAuth PKCE flow.
- Query params:
  - `code_challenge` (base64url SHA-256 of client `code_verifier`)
  - `code_challenge_method=S256`
  - `state` (opaque random CSRF nonce)
  - `redirect_uri=aibuild534://oauth/callback`
- Response: `302 Found` redirecting to GitHub App OAuth authorize URL.

### `POST /v1/auth/github/exchange`
Exchanges the authorization code after deep-link callback.
```json
{
  "code": "github_auth_code",
  "code_verifier": "client_pkce_verifier",
  "state": "csrf_nonce",
  "redirect_uri": "aibuild534://oauth/callback"
}
```
Response `200 OK`:
```json
{
  "session_token": "short_lived_opaque_relay_token",
  "username": "octocat",
  "avatar_url": "https://avatars.githubusercontent.com/u/583231",
  "installation_id": "12345678"
}
```

### `DELETE /v1/auth/session`
Revokes the active relay session token (`204 No Content`).

## Repository & GitHub Actions Relay Endpoints
All require `Authorization: Bearer <session_token>` and forward `X-RateLimit-Remaining` and `X-RateLimit-Reset` headers.

- `GET /v1/repos` — Lists repositories accessible via the user's GitHub App installation.
- `POST /v1/repos/ensure` — Creates or reuses a repository (`{ "name": "slug", "private": true }`).
- `POST /v1/repos/{owner}/{repo}/push-tree` — Commits validated file entries via Git Data API, preserving POSIX executable mode `100755` for `gradlew`.
- `POST /v1/repos/{owner}/{repo}/dispatch` — Triggers `.github/workflows/android-build.yml` via `workflow_dispatch` with `build_variant`, `release_tag`, and `create_release`.
- `GET /v1/repos/{owner}/{repo}/runs?per_page=20` — Returns normalized workflow runs and job step statuses.
- `GET /v1/repos/{owner}/{repo}/runs/{runId}/logs` — Streams run logs as UTF-8 text.
- `GET /v1/repos/{owner}/{repo}/releases` — Lists GitHub Release tags, APK asset sizes, SHA-256 checksums, and Range-capable HTTPS download URLs.

## Webhook Endpoint
- `POST /webhooks/github`
  - Verifies `X-Hub-Signature-256` HMAC using the server webhook secret.
  - Subscribed events: `workflow_run`, `workflow_job`, `release`.
  - Updates relay run/release cache to minimize REST polling and rate-limit pressure.
