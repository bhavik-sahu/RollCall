# RollCall

Work-visibility backend for project managers (GitHub first, then Jira, Google Calendar, and Slack).

## Folder Structure

- `backend/` — Spring Boot 3 (Java 21, Maven) API, Flyway migrations, Dockerfile, and Testcontainers integration tests.
- `frontend/` — Static prototype UI (untouched in M0).
- `.devcontainer/` — GitHub Codespaces configuration with Java 21, Maven, and Docker-outside-of-Docker.
- `.github/workflows/` — GitHub Actions CI running `mvn verify`.
- `render.yaml` — Render Blueprint for the `dev` web service.

---

## Step-by-Step Setup (Neon + Codespaces + Render)

### 1. Create a Neon `dev` Project & Copy Both Connection Strings
1. Sign in to [Neon](https://neon.tech) and create a new project (e.g. `rollcall-dev`) with PostgreSQL 16.
2. In the Neon Console **Connection Details**, select **Java / JDBC** (or build the JDBC URL from the host/db/user/password):
   - **Pooled connection string** (contains `-pooler` in the hostname):
     ```text
     jdbc:postgresql://<endpoint>-pooler.<region>.aws.neon.tech/<dbname>?sslmode=require
     ```
     Save this for `DATABASE_URL`.
   - **Direct connection string** (toggle **Pooled connection** OFF; no `-pooler` in hostname):
     ```text
     jdbc:postgresql://<endpoint>.<region>.aws.neon.tech/<dbname>?sslmode=require
     ```
     Save this for `DATABASE_DIRECT_URL`.
3. Note your `DATABASE_USER` and `DATABASE_PASSWORD`.

### 2. Create the GitHub OAuth App (Dev)
1. In GitHub, go to **Settings → Developer settings → OAuth Apps → New OAuth App**.
2. Fill in:
   - **Application name:** `RollCall Dev`
   - **Homepage URL:** `https://<your-render-dev-host>.onrender.com`
   - **Authorization callback URL:** `https://<your-render-dev-host>.onrender.com/login/oauth2/code/github`
   *(For testing OAuth inside Codespaces, create a second OAuth App with your Codespaces forwarded port-8080 URL as the callback.)*
3. Copy the **Client ID** and generate a **Client Secret**.

### 2b. Register the GitHub App (Dev — For Org/Repo Connection)
1. In GitHub, go to **Settings → Developer settings → GitHub Apps → New GitHub App**.
2. Fill in:
   - **GitHub App name:** e.g. `RollCall Dev` (note the URL slug → `GITHUB_APP_SLUG`)
   - **Homepage URL:** `https://<your-render-dev-host>.onrender.com`
   - **Callback URL:** `https://<your-render-dev-host>.onrender.com/api/github/install/callback`
   - **Setup URL:** `https://<your-render-dev-host>.onrender.com/api/github/install/callback`
   - Check **"Request user authorization (OAuth) during installation"** (REQUIRED for callback ownership verification).
   - **Repository permissions:** `Metadata: Read-only`, `Pull requests: Read-only`, `Contents: Read-only`, `Checks: Read-only`.
3. Generate a **Client Secret** (`GITHUB_APP_CLIENT_SECRET`), note the **App ID** (`GITHUB_APP_ID`) and **Client ID** (`GITHUB_APP_CLIENT_ID`), set a **Webhook Secret** (`GITHUB_APP_WEBHOOK_SECRET`), set the **Webhook URL** to `https://<your-render-dev-host>.onrender.com/api/github/webhook`, and generate a **Private Key** (`.pem`).
4. Base64-encode the PEM file into a single line (no newlines):
   ```bash
   base64 -w 0 < your-app-private-key.pem
   ```
   Set the output as `GITHUB_APP_PRIVATE_KEY_BASE64`. (Never commit `.pem` or `.key` files.)

### 3. Set GitHub Codespaces Secrets
1. In your GitHub repository, go to **Settings → Secrets and variables → Codespaces**.
2. Add the following repository secrets:
   - `DATABASE_URL`
   - `DATABASE_DIRECT_URL`
   - `DATABASE_USER`
   - `DATABASE_PASSWORD`
   - `GITHUB_OAUTH_CLIENT_ID`
   - `GITHUB_OAUTH_CLIENT_SECRET`
   - `GITHUB_APP_ID`
   - `GITHUB_APP_SLUG`
   - `GITHUB_APP_CLIENT_ID`
   - `GITHUB_APP_CLIENT_SECRET`
   - `GITHUB_APP_PRIVATE_KEY_BASE64`
   - `GITHUB_APP_WEBHOOK_SECRET`
   - `APP_BASE_URL` (e.g. your Codespaces forwarded port-8080 URL, or `http://localhost:8080` via `.devcontainer/devcontainer.json`)
   - `SPRING_PROFILES_ACTIVE` = `dev` (required — there is no silent default profile; `.devcontainer/devcontainer.json` also sets `SPRING_PROFILES_ACTIVE=dev` via `remoteEnv` for convenience in Codespaces)

### 4. Run the App & Tests Inside GitHub Codespaces
1. Open the repository in **GitHub Codespaces** (`.devcontainer/devcontainer.json` installs Java 21, Maven, and Docker-outside-of-Docker).
2. Run the integration tests (uses Testcontainers PostgreSQL, no Neon connection needed):
   ```bash
   cd backend
   mvn -B verify
   ```
3. Run the Spring Boot app against your Neon `dev` database:
   ```bash
   cd backend
   mvn spring-boot:run
   ```
4. Verify locally in Codespaces:
   ```bash
   curl http://localhost:8080/actuator/health
   curl http://localhost:8080/api/ping
   ```

### 5. Connect the Repo to Render & Deploy `dev`
1. In the [Render Dashboard](https://dashboard.render.com), click **New + → Blueprint** and connect your GitHub repository.
2. Render detects `render.yaml` and creates the `rollcall-dev` web service (`region: singapore`, `plan: free`, `SPRING_PROFILES_ACTIVE=dev` — required because there is no silent default profile).
3. In the `rollcall-dev` service **Environment** settings, fill in the `sync: false` secret values:
   - `DATABASE_URL` (Neon pooled JDBC URL with `sslmode=require`)
   - `DATABASE_DIRECT_URL` (Neon direct JDBC URL with `sslmode=require`)
   - `DATABASE_USER`
   - `DATABASE_PASSWORD`
   - `GITHUB_OAUTH_CLIENT_ID`
   - `GITHUB_OAUTH_CLIENT_SECRET`
   - `APP_BASE_URL` (e.g. `https://<your-render-dev-host>.onrender.com`)
4. Trigger/wait for the deploy (auto-deploys on push to `main`).

### 6. Verify the Deployed Service
Once Render marks the service **Live**, test the endpoints using your Render URL:
```bash
curl https://<your-render-service>.onrender.com/actuator/health
# Expected: {"status":"UP","components":{"db":{"status":"UP"}}}

curl https://<your-render-service>.onrender.com/api/ping
# Expected: {"status":"UP","time":"...Z"}
```

### 7. Manual Test Script (GitHub App Connect & Repo Selection)
After logging in via `/oauth2/authorization/github` and creating a workspace (`WORKSPACE_ID`), run in your browser DevTools console on the same origin:
```js
const xsrf = document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1];
const headers = { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': decodeURIComponent(xsrf) };

// 1. Get GitHub App install URL and open it in the browser to authorize & install
const { url } = await fetch(`/api/workspaces/${WORKSPACE_ID}/github/install-url`, { method: 'POST', headers }).then(r => r.json());
console.log('Open to install:', url);

// 2. After callback redirects to ?github=connected, list available repos
const available = await fetch(`/api/workspaces/${WORKSPACE_ID}/github/repos/available`).then(r => r.json());
console.log('Available:', available);

// 3. Track two repositories
const twoIds = available.slice(0, 2).map(r => r.githubRepoId);
await fetch(`/api/workspaces/${WORKSPACE_ID}/github/repos/tracked`, {
  method: 'PUT', headers, body: JSON.stringify({ githubRepoIds: twoIds })
}).then(r => r.json());

// 4. Note: Disconnecting via DELETE /api/workspaces/${WORKSPACE_ID}/github/installation
// removes RollCall rows only; you must also uninstall the app on GitHub.
```

### 8. Core Read APIs (M4)

All endpoints below are scoped under `/api/workspaces/{id}` and require an authenticated session. Non-members receive `404` with an identical generic body. Only `tracked = true` repositories are visible.

| Endpoint | Role Rules | Query Params | Summary |
|---|---|---|---|
| `GET /pull-requests` | `PM`: all; `DEVELOPER`: own authored PRs only (`404` if `author` is someone else) | `repo`, `state` (`open\|merged\|closed\|draft`), `author`, `q` (max 100 chars), `from`, `to` (max 90d), `cursor`, `limit` (default 25, max 100) | Paginated PRs with activity in range, `ciStatus`, `reviewSummary` |
| `GET /pull-requests/{prId}` | `PM`: any tracked PR; `DEVELOPER`: own authored PRs only (`404` otherwise) | — | PR detail with `reviews`, linked `commits`, and `checkRuns` |
| `GET /team` | `PM`: full metrics (capped at 200); `DEVELOPER`: identity + `repos` only (no counts/timestamps) | `repo`, `from`, `to` | Active non-bot contributors in range |
| `GET /developers/{githubId}/profile` | `PM`: any contributor; `DEVELOPER`: self only (`404` for others) | `repo`, `from`, `to`, `cursor`, `limit` | Header, counts, `timeline`, `pullRequests`, `reviews` |
| `GET /activity` | `PM`: all; `DEVELOPER`: own entries only (`404` if `author` is someone else) | `repo`, `author`, `type` (`commit\|pr_opened\|pr_merged\|pr_closed\|review`), `from`, `to`, `cursor`, `limit` | Chronological workspace activity feed |
| `GET /repos/summary` | `PM` only (`403` for `DEVELOPER`) | `from`, `to` | Per-tracked-repo summary cards (`openPrs`, `mergedInRange`, `waitingForReview`, `failingCi`, `contributorsCount`) |

Example `GET /api/workspaces/{id}/pull-requests` response:
```json
{
  "items": [
    {
      "id": "...",
      "repo": { "id": "...", "fullName": "acme/api" },
      "number": 101,
      "title": "Add JWT cache",
      "state": "open",
      "draft": false,
      "author": { "githubId": 1002, "login": "dev-one", "memberLinked": true },
      "headRef": "feat/jwt",
      "baseRef": "main",
      "additions": 120,
      "deletions": 15,
      "changedFiles": 4,
      "createdAt": "2026-12-10T10:00:00Z",
      "updatedAt": "2026-12-12T08:00:00Z",
      "mergedAt": null,
      "closedAt": null,
      "ageDays": 2,
      "ciStatus": "PASSING",
      "reviewSummary": { "approvals": 1, "changesRequested": 0, "comments": 0, "reviewers": ["pm-lead"] }
    }
  ],
  "nextCursor": "MTczNDAxMjAwMDowfC4uLg"
}
```

### 9. Flags, Settings, Dashboard Summary & Standup Digest (M5)

All endpoints are under `/api/workspaces/{id}` and enforce workspace membership (`404` for non-members) and tracked-repo visibility.

| Endpoint | Role Rules | Params / Body | Summary |
|---|---|---|---|
| `GET /flags` | `PM`: all flags; `DEVELOPER`: own PR flags only | `repo`, `rule`, `severity`, `includeDismissed`, `cursor`, `limit` | On-read deterministic flags sorted by severity then age |
| `POST /flags/dismiss` | `PM` only (`403` for `DEVELOPER`) | `{ "rule", "subjectKey" }` | Idempotently dismisses a flag (`404` if subject not in tracked workspace data) |
| `DELETE /flags/dismiss` | `PM` only (`403` for `DEVELOPER`) | `{ "rule", "subjectKey" }` | Idempotently restores a dismissed flag |
| `GET /settings` | Any member | — | Returns workspace flag thresholds (defaults if no row) |
| `PATCH /settings` | `PM` only (`403` for `DEVELOPER`) | `{ staleReviewDays, largePrLines, ... }` | Validates & persists threshold overrides (`400` on invalid range) |
| `GET /summary` | `PM`: workspace; `DEVELOPER`: own PRs/flags only | `repo`, `from`, `to` | KPIs, turnaround median/average, flag counts, zero-filled daily series, status distribution |
| `GET /standup` | `PM`: all; `DEVELOPER`: own section only | `repo`, `from`, `to` (default 24h) | Deterministic digest grouped `repo -> person -> shipped / inProgress / blockers` |

Example `GET /api/workspaces/{id}/flags` response:
```json
{
  "items": [
    {
      "rule": "STALE_REVIEW",
      "severity": "HIGH",
      "repo": { "id": "...", "fullName": "acme/api" },
      "subject": { "type": "PR", "key": "pr:...", "label": "#142 Refactor JWT parser" },
      "since": "2026-12-12T12:00:00Z",
      "detail": "Awaiting first review for 4 days",
      "pr": { "id": "...", "number": 142 },
      "dismissed": false
    }
  ],
  "nextCursor": null
}
```

### Installation Diagnostics, Backfill Repo Errors, and Ingest Warnings (M5.5)

- `GET /api/workspaces/{id}/github/installation` (PM only): now also returns live GitHub App diagnostics (cached for 60 seconds per installation):
  - `grantedPermissions`, `requiredPermissions` (`metadata:read`, `pull_requests:read`, `contents:read`, `issues:read`, `checks:read`, `statuses:read`), `missingPermissions`
  - `subscribedEvents`, `requiredEvents` (`pull_request`, `pull_request_review`, `push`, `check_run`, `issues`), `missingEvents`
  - `repositorySelection`, `suspendedAt`, `diagnosticsAvailable` (`false` with `null` live diagnostic fields if GitHub is unreachable — never 500).
- `GET /api/workspaces/{id}/github/backfill` (PM only): `counts` now includes `windowDays`, `windowStart`, `apiCalls`, and `repoErrors` (`[{ "repo": "owner/name", "code": "..." }]`).
  - Repo-level errors (`REPO_FORBIDDEN`, `REPO_NOT_FOUND`, `REPO_EMPTY`) finish the job as `PARTIAL` instead of silently skipping the repo; installation-level auth failures finish as `FAILED` with `errorCode: "INSTALLATION_UNAVAILABLE"`; a healthy repo with 0 PRs and 0 commits finishes as `COMPLETED`.
- `GET /api/workspaces/{id}/ingest/status` (PM only): now includes `warnings`:

| Warning Code | Meaning | How to Fix |
|---|---|---|
| `MISSING_PERMISSIONS` | One or more required GitHub App permissions are missing or below `read`. | Update the GitHub App permissions in GitHub App settings and accept the new permissions on the installation. |
| `MISSING_EVENTS` | One or more required webhook events (`pull_request`, `pull_request_review`, `push`, `check_run`, `issues`) are not subscribed. | Enable the missing webhook events in the GitHub App settings. |
| `NO_WEBHOOK_EVENTS_RECEIVED` | The installation is older than 10 minutes and no webhook deliveries have been received. | Verify the webhook URL (`{APP_BASE_URL}/api/github/webhook`), `GITHUB_APP_WEBHOOK_SECRET`, and active webhook delivery in GitHub App settings. |
| `BACKFILL_REPO_ERRORS` | The latest backfill job encountered per-repository errors (`REPO_FORBIDDEN`, `REPO_NOT_FOUND`, or `REPO_EMPTY`). | Inspect `latestBackfillJob.counts.repoErrors` and verify repository access or untrack archived/empty/removed repositories. |

### Frontend & Vercel Proxy Setup (M7)

- **Backend proxy target (`vercel.json`):** `https://rollcall-papo.onrender.com`
- **Rewrites:** `frontend/vercel.json` proxies `/api/:path*`, `/oauth2/:path*`, and `/login/oauth2/:path*` to `https://rollcall-papo.onrender.com` so the browser only talks to one origin (`https://rollcall-virid.vercel.app`). Vercel rewrites forward `Set-Cookie` headers (`SESSION` with `HttpOnly; Secure; SameSite=Lax` and JS-readable `XSRF-TOKEN`) cleanly on the same origin.
- **Security headers:** `Content-Security-Policy` (`default-src 'self'`, `script-src 'self'`, `object-src 'none'`, `connect-src 'self'`, `img-src 'self' https://avatars.githubusercontent.com data:`, `frame-ancestors 'none'`, `base-uri 'self'`, `form-action 'self'`), `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and `Referrer-Policy: strict-origin-when-cross-origin`. All inline event handlers were converted to `data-rc-*` delegated listeners so `script-src 'self'` requires no `'unsafe-inline'`.
- **Invite links:** `POST /api/workspaces/{id}/invites` accepts `{ role, githubLogin, label }` (optional `label` 1–60 plain-text chars; `githubLogin` normalized by trimming and stripping leading `@`, validated against GitHub username rules) and returns `acceptUrl` as `{APP_BASE_URL}/#/invite/{token}`. `GET /api/workspaces/{id}/invites` returns `id`, `role`, `githubLogin`, `label`, `createdAt`, `expiresAt`, and `createdBy` (display name only; never tokens or hashes). On `#/invite/{token}`, the SPA immediately strips the token from the address bar via `history.replaceState`, holds `{token, savedAt}` in `sessionStorage` for up to 30 minutes if login is required, submits it via `POST /api/invites/accept`, and clears it on success, failure, or logout.
- **Demo mode:** Append `?demo=1` (or click **View demo** on `#/login`) to view mock data with a visible `Demo data` badge. Real sessions never fall back to mock data.

#### Local Frontend Development (Mock API Server)

```bash
node frontend/dev/mock-api.js
```

Open `http://localhost:3000` for a PM session (or `http://localhost:3000/?role=developer` for a Developer session). `frontend/.vercelignore` excludes `dev/`, `tests/`, and `package.json` from Vercel deployments.

#### Frontend Tests

```bash
cd frontend
npm test
# or directly: node --test tests/*.test.js
```

#### Cutover Checklist

a) Deploy backend with the new code.
b) In the GitHub OAuth App **ADD** the redirect URI `https://rollcall-virid.vercel.app/login/oauth2/code/github` (keep the Render one until cutover is verified).
c) In the GitHub App **ADD** the callback and setup URL `https://rollcall-virid.vercel.app/api/github/install/callback` if the form allows several; otherwise replace the single one at cutover.
d) Keep the webhook URL on Render: `https://rollcall-papo.onrender.com/api/github/webhook`.
e) Set `APP_BASE_URL` on Render to `https://rollcall-virid.vercel.app` at cutover.
f) Test login, install, invite and logout on the Vercel address, then remove the old URLs.


