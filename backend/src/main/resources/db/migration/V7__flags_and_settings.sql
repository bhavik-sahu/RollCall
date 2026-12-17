-- V7__flags_and_settings.sql
-- Workspace flag thresholds, flag dismissals, and indexes for M5 on-read rule evaluation & summary queries.

CREATE TABLE workspace_settings (
    workspace_id                 UUID PRIMARY KEY REFERENCES workspace(id) ON DELETE CASCADE,
    stale_review_days            INT NOT NULL DEFAULT 2,
    large_pr_lines               INT NOT NULL DEFAULT 800,
    quiet_days                   INT NOT NULL DEFAULT 3,
    changes_requested_stale_days INT NOT NULL DEFAULT 3,
    bottleneck_share_percent     INT NOT NULL DEFAULT 60,
    bottleneck_min_reviews       INT NOT NULL DEFAULT 10,
    bottleneck_window_days       INT NOT NULL DEFAULT 14,
    updated_by                   UUID NULL REFERENCES member(id) ON DELETE SET NULL,
    updated_at                   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE flag_dismissal (
    id           UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    rule         TEXT NOT NULL,
    subject_key  TEXT NOT NULL,
    dismissed_by UUID NULL REFERENCES member(id) ON DELETE SET NULL,
    dismissed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_flag_dismissal_ws_rule_subject UNIQUE (workspace_id, rule, subject_key)
);

CREATE INDEX idx_flag_dismissal_ws ON flag_dismissal(workspace_id);

-- Partial index for open PR flag rules and summary open/waiting-for-review counts
CREATE INDEX idx_pull_request_ws_open_draft
    ON pull_request(workspace_id, repo_id, draft, updated_at_gh)
    WHERE state = 'open';

-- Composite index for latest check_run per check name on (workspace_id, repo_id, head_sha)
CREATE INDEX idx_check_run_ws_repo_sha_name
    ON check_run(workspace_id, repo_id, head_sha, name, updated_at DESC);

-- Composite index for first/latest review per PR
CREATE INDEX idx_pr_review_ws_pr_submitted
    ON pr_review(workspace_id, pull_request_id, submitted_at DESC);
