-- V5__ingest_pipeline.sql
-- GitHub webhook receiver, PR/review/commit/check_run/issue telemetry, backfill jobs, and job locks.
-- All timestamps are UTC (TIMESTAMPTZ). Data minimization: no diffs, patches, file contents, or emails.

CREATE TABLE webhook_event (
    id              UUID PRIMARY KEY,
    delivery_id     TEXT NOT NULL UNIQUE,
    event_type      TEXT NOT NULL,
    action          TEXT NULL,
    installation_id BIGINT NULL,
    workspace_id    UUID NULL REFERENCES workspace(id) ON DELETE CASCADE,
    payload         JSONB NULL,
    status          TEXT NOT NULL CHECK (status IN ('RECEIVED', 'PROCESSING', 'PROCESSED', 'IGNORED', 'FAILED')),
    attempts        INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_error      TEXT NULL,
    received_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed_at    TIMESTAMPTZ NULL
);

CREATE INDEX idx_webhook_event_workspace_id ON webhook_event(workspace_id);
CREATE INDEX idx_webhook_event_status_next_attempt ON webhook_event(status, next_attempt_at);
CREATE INDEX idx_webhook_event_received_at ON webhook_event(received_at);

CREATE TABLE pull_request (
    id               UUID PRIMARY KEY,
    workspace_id     UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    repo_id          UUID NOT NULL REFERENCES github_repo(id) ON DELETE CASCADE,
    github_pr_id     BIGINT NOT NULL,
    number           INT NOT NULL,
    title            TEXT NOT NULL,
    state            TEXT NOT NULL CHECK (state IN ('open', 'closed', 'merged')),
    draft            BOOLEAN NOT NULL DEFAULT false,
    author_github_id BIGINT NULL,
    author_login     TEXT NOT NULL,
    base_ref         TEXT NOT NULL,
    head_ref         TEXT NOT NULL,
    head_sha         TEXT NOT NULL,
    additions        INT NOT NULL DEFAULT 0,
    deletions        INT NOT NULL DEFAULT 0,
    changed_files    INT NOT NULL DEFAULT 0,
    created_at_gh    TIMESTAMPTZ NOT NULL,
    updated_at_gh    TIMESTAMPTZ NOT NULL,
    closed_at        TIMESTAMPTZ NULL,
    merged_at        TIMESTAMPTZ NULL,
    merged_by_login  TEXT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_pull_request_ws_repo_gh UNIQUE (workspace_id, repo_id, github_pr_id)
);

CREATE INDEX idx_pull_request_workspace_id ON pull_request(workspace_id);
CREATE INDEX idx_pull_request_repo_id ON pull_request(repo_id);
CREATE INDEX idx_pull_request_ws_repo_state ON pull_request(workspace_id, repo_id, state);
CREATE INDEX idx_pull_request_ws_head_sha ON pull_request(workspace_id, head_sha);

CREATE TABLE pr_review (
    id                 UUID PRIMARY KEY,
    workspace_id       UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    pull_request_id    UUID NOT NULL REFERENCES pull_request(id) ON DELETE CASCADE,
    github_review_id   BIGINT NOT NULL,
    reviewer_github_id BIGINT NULL,
    reviewer_login     TEXT NOT NULL,
    state              TEXT NOT NULL CHECK (state IN ('APPROVED', 'CHANGES_REQUESTED', 'COMMENTED', 'DISMISSED')),
    submitted_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_pr_review_ws_gh UNIQUE (workspace_id, github_review_id)
);

CREATE INDEX idx_pr_review_workspace_id ON pr_review(workspace_id);
CREATE INDEX idx_pr_review_pull_request_id ON pr_review(pull_request_id);

CREATE TABLE commit (
    id               UUID PRIMARY KEY,
    workspace_id     UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    repo_id          UUID NOT NULL REFERENCES github_repo(id) ON DELETE CASCADE,
    sha              TEXT NOT NULL,
    author_github_id BIGINT NULL,
    author_login     TEXT NULL,
    author_name      TEXT NOT NULL,
    message_subject  TEXT NOT NULL,
    committed_at     TIMESTAMPTZ NOT NULL,
    pull_request_id  UUID NULL REFERENCES pull_request(id) ON DELETE SET NULL,
    branch           TEXT NULL,
    CONSTRAINT uq_commit_ws_repo_sha UNIQUE (workspace_id, repo_id, sha)
);

CREATE INDEX idx_commit_workspace_id ON commit(workspace_id);
CREATE INDEX idx_commit_repo_id ON commit(repo_id);
CREATE INDEX idx_commit_pull_request_id ON commit(pull_request_id);
CREATE INDEX idx_commit_ws_committed_at ON commit(workspace_id, committed_at DESC);

CREATE TABLE check_run (
    id                  UUID PRIMARY KEY,
    workspace_id        UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    repo_id             UUID NOT NULL REFERENCES github_repo(id) ON DELETE CASCADE,
    github_check_run_id BIGINT NOT NULL,
    head_sha            TEXT NOT NULL,
    name                TEXT NOT NULL,
    status              TEXT NOT NULL,
    conclusion          TEXT NULL,
    completed_at        TIMESTAMPTZ NULL,
    updated_at          TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_check_run_ws_gh UNIQUE (workspace_id, github_check_run_id)
);

CREATE INDEX idx_check_run_workspace_id ON check_run(workspace_id);
CREATE INDEX idx_check_run_repo_id ON check_run(repo_id);
CREATE INDEX idx_check_run_ws_head_sha ON check_run(workspace_id, head_sha);

CREATE TABLE issue (
    id              UUID PRIMARY KEY,
    workspace_id    UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    repo_id         UUID NOT NULL REFERENCES github_repo(id) ON DELETE CASCADE,
    github_issue_id BIGINT NOT NULL,
    number          INT NOT NULL,
    title           TEXT NOT NULL,
    state           TEXT NOT NULL,
    author_login    TEXT NOT NULL,
    assignee_logins TEXT[] NOT NULL DEFAULT '{}',
    labels          TEXT[] NOT NULL DEFAULT '{}',
    created_at_gh   TIMESTAMPTZ NOT NULL,
    updated_at_gh   TIMESTAMPTZ NOT NULL,
    closed_at       TIMESTAMPTZ NULL,
    CONSTRAINT uq_issue_ws_repo_gh UNIQUE (workspace_id, repo_id, github_issue_id)
);

CREATE INDEX idx_issue_workspace_id ON issue(workspace_id);
CREATE INDEX idx_issue_repo_id ON issue(repo_id);
CREATE INDEX idx_issue_ws_repo_state ON issue(workspace_id, repo_id, state);

CREATE TABLE backfill_job (
    id           UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    status       TEXT NOT NULL CHECK (status IN ('RUNNING', 'COMPLETED', 'PARTIAL', 'FAILED')),
    started_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at  TIMESTAMPTZ NULL,
    counts       JSONB NOT NULL DEFAULT '{}'::jsonb,
    error_code   TEXT NULL
);

CREATE INDEX idx_backfill_job_workspace_id ON backfill_job(workspace_id);
CREATE INDEX idx_backfill_job_ws_started_at ON backfill_job(workspace_id, started_at DESC);
CREATE UNIQUE INDEX uq_backfill_job_running_ws ON backfill_job(workspace_id) WHERE status = 'RUNNING';

CREATE TABLE job_lock (
    name         TEXT PRIMARY KEY,
    locked_until TIMESTAMPTZ NOT NULL,
    locked_by    TEXT NOT NULL
);
