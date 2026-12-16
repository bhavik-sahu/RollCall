-- V6__read_api_indexes.sql
-- Composite indexes for M4 keyset pagination, author-scoped developer views, and range aggregations.

CREATE INDEX idx_pull_request_ws_updated_id
    ON pull_request (workspace_id, updated_at_gh DESC, id DESC);

CREATE INDEX idx_pull_request_ws_repo_updated_id
    ON pull_request (workspace_id, repo_id, updated_at_gh DESC, id DESC);

CREATE INDEX idx_pull_request_ws_author_updated_id
    ON pull_request (workspace_id, author_github_id, updated_at_gh DESC, id DESC);

CREATE INDEX idx_commit_ws_repo_committed_id
    ON commit (workspace_id, repo_id, committed_at DESC, id DESC);

CREATE INDEX idx_commit_ws_author_committed
    ON commit (workspace_id, author_github_id, committed_at DESC);

CREATE INDEX idx_pr_review_ws_submitted_id
    ON pr_review (workspace_id, submitted_at DESC, id DESC);

CREATE INDEX idx_pr_review_ws_reviewer_submitted
    ON pr_review (workspace_id, reviewer_github_id, submitted_at DESC);
