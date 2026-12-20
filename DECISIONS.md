# RollCall Architecture Decisions

## 1. Cloud-First Development (Codespaces + Neon + Render)
- **Decision:** No local database or Docker Compose setup. Development happens in GitHub Codespaces against a dedicated Neon `dev` PostgreSQL database, and deployments target Render.
- **Trade-off:** Requires internet access for development, but eliminates "works on my machine" drift and matches the production cloud topology from day one.

## 2. Separate Neon Connection Strings: Pooled for App, Direct for Flyway
- **Decision:** `DATABASE_URL` points to Neon's PgBouncer-pooled endpoint for HikariCP (`maximum-pool-size: 5`), while `DATABASE_DIRECT_URL` points to Neon's direct endpoint for Flyway (`spring.flyway.url`).
- **Trade-off:** Requires managing two URL env vars instead of one, but avoids PgBouncer transaction-pooling issues with Flyway advisory locks and DDL statements while still keeping app connection overhead low.

## 3. Flyway-Only Schema Management
- **Decision:** All schema changes go through versioned Flyway SQL migrations (`db/migration/V*__*.sql`). `spring.jpa.hibernate.ddl-auto` is locked to `validate`. Applied migrations are never edited.
- **Trade-off:** Slightly slower iteration when changing tables compared to Hibernate `update`, but guarantees deterministic, auditable, reversible-by-new-migration schemas across dev and prod.

## 4. UTC Everywhere
- **Decision:** JVM default timezone, Hibernate JDBC timezone (`hibernate.jdbc.time_zone: UTC`), Jackson serialization (`spring.jackson.time-zone: UTC`), and PostgreSQL columns (`TIMESTAMPTZ`) all operate in UTC.
- **Trade-off:** Clients/UI must format UTC timestamps into local time for display, but backend comparisons, standup windows, and cross-timezone telemetry remain unambiguous.

## 5. Strict Dev / Prod Separation
- **Decision:** `dev` and `prod` use separate Neon databases, separate Render services, and separate Spring profiles (`SPRING_PROFILES_ACTIVE=dev` vs `prod`). `dev` auto-deploys from `main`; `prod` will use manual deploys only.
- **Trade-off:** Slightly more initial setup in Render and Neon, but prevents accidental schema or data corruption in production.

## 6. No Silent Default Profile (`SPRING_PROFILES_ACTIVE`)
- **Decision:** `spring.profiles.active` maps strictly to `${SPRING_PROFILES_ACTIVE}` with no fallback default. Codespaces sets `SPRING_PROFILES_ACTIVE=dev` via `.devcontainer/devcontainer.json` `remoteEnv`, and Render sets it explicitly per service.
- **Trade-off:** Starting the JAR without `SPRING_PROFILES_ACTIVE` fails immediately at boot, which prevents a misconfigured production container from silently running with `dev` logging or settings.

## 7. JDBC-Backed Sessions in PostgreSQL (`SPRING_SESSION`)
- **Decision:** Sessions are stored in PostgreSQL via `spring-session-jdbc`, with schema managed by Flyway (`V3__spring_session.sql`), `spring.session.jdbc.initialize-schema=never`, and an hourly `cleanup-cron` (`0 0 * * * *`).
- **Trade-off:** Slightly higher DB read/write traffic per authenticated request compared to in-memory sessions, but sessions survive Render redeploys and container restarts. Running session cleanup hourly rather than every minute avoids waking Neon's idle serverless compute.

## 13. Configured `APP_BASE_URL` for Invite Links
- **Decision:** Invite `acceptUrl` values are built from the required `APP_BASE_URL` environment variable rather than the incoming request's `Host` header.
- **Trade-off:** Requires configuring `APP_BASE_URL` per environment (Render / Codespaces), but prevents Host-header poisoning in generated invite links.

## 14. Global Unique GitHub `installation_id` & One Installation per Workspace
- **Decision:** `github_installation.installation_id` is globally `UNIQUE`, and `github_installation.workspace_id` is `UNIQUE` (one installation per workspace for now).
- **Trade-off:** A workspace cannot attach multiple GitHub orgs yet, and two workspaces cannot share the same GitHub App installation, which guarantees strict tenant isolation for incoming webhooks and telemetry.

## 15. User-Authorization Check in GitHub App Install Callback
- **Decision:** The install callback exchanges `code` for an in-memory user token and verifies `installation_id` appears in `GET /user/installations`, while also consuming a single-use SHA-256-hashed `github_install_state` nonce bound to the current PM.
- **Trade-off:** Requires "Request user authorization (OAuth) during installation" to be enabled on the GitHub App, but prevents an attacker from attaching another org's `installation_id` by tampering with callback query parameters.

## 16. In-Memory Installation Token Cache (Never Persisted)
- **Decision:** Installation access tokens are cached in memory (`ConcurrentHashMap`) per `installation_id` and refreshed when less than 5 minutes remain (with a single retry on `401`). Neither App installation tokens nor user OAuth tokens are persisted to PostgreSQL or logged.
- **Trade-off:** Tokens are re-fetched from GitHub after container restarts, but zero GitHub credentials are stored at rest.

## 17. Async Webhook Processing & Slow 30-Minute Safety-Net Sweep
- **Decision:** `POST /api/github/webhook` verifies `X-Hub-Signature-256` (constant-time HMAC-SHA256) on raw bytes (capped at 25 MB), stores idempotently by `delivery_id`, returns `202` immediately, and triggers a bounded `@Async` executor. A safety-net sweep runs every 30 minutes (`ingest.sweep-interval-minutes`, default 30) using `SELECT ... FOR UPDATE SKIP LOCKED` and a 10-minute `PROCESSING` lease.
- **Trade-off:** Delayed retries or crash recovery take up to 30 minutes, but webhooks normally process immediately via `@Async` and a 30-minute cadence avoids keeping Neon's serverless compute awake during idle periods.

## 18. Data Minimization & Out-of-Order Protection
- **Decision:** RollCall stores PR/review/commit/check-run/issue metadata without diffs, patches, file contents, or email addresses, and does not store `member_id` on telemetry rows (mapped at read time via `member_identity.external_id`). Upserts enforce `WHERE excluded.updated_at >= existing.updated_at` so out-of-order webhooks never overwrite newer state.
- **Trade-off:** Read queries join `member_identity` when attributing work to RollCall members, in exchange for clean re-linking if a user joins later.

## 8. Session Cookie Security & Proxy Headers
- **Decision:** Cookies use `HttpOnly=true`, `SameSite=Lax`, and `Secure=true` in `prod` (`Secure=false` in `dev` for Codespaces/HTTP). `server.forward-headers-strategy=framework` is enabled so OAuth2 redirect URIs resolve to `https://` behind Render's TLS proxy.
- **Trade-off:** `SameSite=Lax` allows top-level GET redirects from GitHub OAuth callbacks to carry the session cookie while protecting state-changing cross-site requests alongside `CookieCsrfTokenRepository`.

## 9. Tenant Isolation: 404 vs 403
- **Decision:** Non-members of a workspace receive `404 Not Found` on any endpoint for that workspace, while workspace members lacking the required role (e.g., `DEVELOPER` on a `PM` endpoint) receive `403 Forbidden`. All tenant repositories require `workspaceId`.
- **Trade-off:** Slightly more indirection in `WorkspaceAccess`, but prevents workspace ID enumeration by unauthorized users.

## 10. Hashed Invite Tokens & No Stored OAuth Access Tokens
- **Decision:** Workspace invites generate a 32-byte `SecureRandom` token, return it once, and persist only its SHA-256 hash (`invite.token_hash`). GitHub OAuth is login-only: `OAuth2AuthorizedClientService` is a no-op so user OAuth access tokens are never stored.
- **Trade-off:** Lost invite tokens cannot be recovered (PMs must revoke and re-issue), and future GitHub API ingestion (M2+) will use a dedicated GitHub App installation token instead of user OAuth tokens.

## 11. Global vs Tenant Tables & Last-PM Rule
- **Decision:** `member` and `member_identity` (keyed by `(provider, external_id)`) are global so one GitHub account can belong to multiple workspaces; `workspace_member`, `invite`, and future telemetry tables carry `workspace_id`. Workspaces must always retain at least one `PM` (demoting or removing the last `PM` returns `409 Conflict`).
- **Trade-off:** Prevents orphaned workspaces with no administrator.

## 12. Public `/api/ping` (M1 Revisit)
- **Decision:** `/api/ping` remains public for quick uptime checks, returning only `{status, time}` (UTC) with no profile, Flyway version, or internal metadata.
- **Trade-off:** Minimal unauthenticated surface area while keeping synthetic health checks simple.

## 13. Contributor vs Member Model (M4)
- **Decision:** Telemetry rows (`pull_request`, `pr_review`, `commit`) store GitHub numeric IDs and logins, never `member_id`. At read time, contributors are left-joined to `member_identity` (`provider='github'`) and `workspace_member` of the target workspace (`memberLinked=true/false`), with bots excluded and no emails ever returned.
- **Trade-off:** Contributors who have never logged into RollCall still appear in `/team` and `/developers/{githubId}/profile` (`memberLinked=false`), and linking a GitHub account later retroactively links their history.

## 14. Returning 404 to Developers Requesting Other Contributors (M4)
- **Decision:** When a `DEVELOPER` requests another contributor's profile, PR detail, or filters `/pull-requests` or `/activity` by another `author`, RollCall returns `404 Not Found` instead of `403 Forbidden` or an empty list.
- **Trade-off:** Prevents developers from probing whether a given contributor ID or PR UUID exists in the workspace.

## 15. Keyset Pagination & 200-Contributor Cap on `/team` (M4)
- **Decision:** Paginated read APIs (`/pull-requests`, `/activity`, `/developers/{githubId}/profile`) use opaque base64url keyset cursors `(timestamp, id)` with `limit` capped at 100 (no `OFFSET`). `GET /team` is unpaginated but capped at 200 contributors ordered by `lastActivityAt DESC, login ASC`.
- **Trade-off:** Keyset pagination guarantees stable, duplicate-free paging even under concurrent ingestion and avoids `OFFSET` scans at 5,000+ PRs.

## 16. Activity-in-Range Semantic for Pull Requests (M4)
- **Decision:** A PR is included in `[from, to]` if it was created, updated, merged, closed, or received a review within `[from, to]`, appearing at most once.
- **Trade-off:** A PR opened last week and merged today still surfaces in the default 7-day window without duplicating rows.

## 17. Evaluate-on-Read Flags vs Stored Flags (M5)
- **Decision:** Flags are evaluated deterministically on read from `pull_request`, `pr_review`, `check_run`, and `commit` using `workspace_settings` and `flag_dismissal`. Only settings and dismissals are persisted.
- **Trade-off:** Flags never go stale when thresholds change or new webhooks arrive, and zero background jobs are needed (keeping Neon compute idle).

## 18. Inclusive Threshold Boundaries (M5)
- **Decision:** All M5 flag thresholds (`stale_review_days`, `large_pr_lines`, `quiet_days`, `changes_requested_stale_days`, `bottleneck_share_percent`, `bottleneck_min_reviews`, and 2x severity escalations) trigger inclusively (`>=` / `<=` at the exact boundary).
- **Trade-off:** Predictable, easy-to-test boundaries without off-by-one ambiguity.

## 19. DEVELOPER Flag Visibility & Neutral Inactivity Wording (M5)
- **Decision:** `DEVELOPER` callers only see PR-level flags on their own PRs (never `QUIET_CONTRIBUTOR` or `REVIEW_BOTTLENECK`, and never other contributors' PR flags). `QUIET_CONTRIBUTOR` uses the neutral wording `"No GitHub activity for N days"` and never labels contributors as `"idle"` or `"not working"`.
- **Trade-off:** Preserves developer autonomy and avoids punitive framing while surfacing actionable PR blockers.

## M5.5 Decisions

### 1. Explicit Webhook Security Matcher with Trailing Slash
- **Decision:** `SecurityConfig` matches `/api/github/webhook` and `/api/github/webhook/` using `OrRequestMatcher` with `AntPathRequestMatcher`, and `GitHubWebhookController` maps both paths. Spring Security's `StrictHttpFirewall` remains enabled (rejecting `//api/github/webhook` with 400 before filter chains without issuing a CSRF cookie).
- **Why:** In Spring Boot 3.4, `requestMatchers("/api/github/webhook")` did not match `/api/github/webhook/`, causing trailing-slash webhook deliveries in production to fall through to the default CSRF-protected chain (403 + `Set-Cookie: XSRF-TOKEN`).

### 2. Live Installation Diagnostics with 60s In-Memory Cache & Graceful Fallback
- **Decision:** `GET /api/workspaces/{id}/github/installation` fetches `permissions`, `events`, `repository_selection`, and `suspended_at` from `GET /app/installations/{id}` using the App JWT, cached in memory for 60 seconds per installation. If GitHub fails, `diagnosticsAvailable` is `false` with `null` diagnostic fields (never 500, never leaking raw GitHub response bodies).
- **Trade-off:** Avoids hitting GitHub on every page load while surfacing actionable setup warnings (`MISSING_PERMISSIONS`, `MISSING_EVENTS`, `NO_WEBHOOK_EVENTS_RECEIVED`, `BACKFILL_REPO_ERRORS`) on `/ingest/status`.

### 3. Repo-Level Backfill Errors vs. Installation Failures
- **Decision:** Repo-scoped `403` (without rate-limit headers), `404`, and `409` (empty repo) are recorded in `counts.repoErrors` (`REPO_FORBIDDEN`, `REPO_NOT_FOUND`, `REPO_EMPTY`) and mark the job `PARTIAL`, whereas installation-level `401` (after retry) marks the job `FAILED` (`INSTALLATION_UNAVAILABLE`). `counts` also records `windowDays`, `windowStart`, and `apiCalls`.
- **Why:** Prevents silent repo skipping while allowing healthy repositories in the same workspace to complete backfill.

## M7 Decisions

### 1. Same-Origin Vercel Proxy (Option B) & APP_BASE_URL OAuth Redirects
- **Decision:** Vercel proxies `/api/:path*`, `/oauth2/:path*`, and `/login/oauth2/:path*` to the Render backend. Spring Security's GitHub OAuth2 `redirect-uri` is pinned to `${APP_BASE_URL}/login/oauth2/code/github`, and OAuth2 login success/failure handlers redirect to `${APP_BASE_URL}/#/dashboard` and `${APP_BASE_URL}/#/login?error=login_failed`.
- **Why:** Avoids cross-site cookie issues (`SameSite=Lax`, `HttpOnly`, `Secure` session cookies and JS-readable `XSRF-TOKEN` pass through Vercel rewrites on the same origin) and prevents `Host` / `X-Forwarded-Host` header spoofing.

### 2. Fragment-Based Invite URLs & Ephemeral Pending State
- **Decision:** `InviteService` generates `acceptUrl` as `{APP_BASE_URL}/#/invite/{token}`, and the SPA submits `{ token }` via `POST /api/invites/accept`. Immediately upon reading the fragment, the SPA calls `history.replaceState` to remove the token from the URL bar and stores `{ token, savedAt }` in `sessionStorage` (30-minute TTL) only while awaiting OAuth login, clearing it on success, failure, or logout.
- **Why:** URL fragments are never sent in HTTP requests, keeping raw invite tokens out of proxy/server access logs and browser history.

### 3. Strict CSP (`script-src 'self'`, `object-src 'none'`) & Delegated Demo Handlers
- **Decision:** Converted all 93 inline `on*` handlers in `app.js` to `data-rc-*` attributes handled by a single delegated listener so both live and `?demo=1` modes run under `script-src 'self'` without `'unsafe-inline'`.
- **Why:** Eliminates inline script execution surface across the entire app while preserving the existing demo prototype UI.

## M7.2 Decisions

### 1. Identifiable Pending Invites & GitHub Username Normalization
- **Decision:** Added nullable `invite.label` (plain text, 1–60 chars, no control characters) in Flyway `V8__invite_label.sql`, normalized/validated `githubLogin` on invite creation (strip leading `@`, 1–39 GitHub username chars), and returned `createdBy` display name (never email, token, or hash) on `GET /api/workspaces/{id}/invites`.
- **Why:** Makes pending invites easy for PMs to distinguish and revoke without exposing raw tokens, hashes, or email addresses.


