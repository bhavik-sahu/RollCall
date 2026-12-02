-- V4__github_connection.sql
-- GitHub App installation state, tenant-bound installations, and tracked repositories.
-- All timestamps are UTC (TIMESTAMPTZ).

CREATE TABLE github_install_state (
    id           UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    member_id    UUID NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    state_hash   TEXT NOT NULL UNIQUE,
    expires_at   TIMESTAMPTZ NOT NULL,
    used_at      TIMESTAMPTZ NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_github_install_state_workspace_id ON github_install_state(workspace_id);
CREATE INDEX idx_github_install_state_member_id ON github_install_state(member_id);

CREATE TABLE github_installation (
    id                   UUID PRIMARY KEY,
    workspace_id         UUID NOT NULL UNIQUE REFERENCES workspace(id) ON DELETE CASCADE,
    installation_id      BIGINT NOT NULL UNIQUE,
    account_login        TEXT NOT NULL,
    account_id           BIGINT NOT NULL,
    account_type         TEXT NOT NULL CHECK (account_type IN ('User', 'Organization')),
    repository_selection TEXT NOT NULL CHECK (repository_selection IN ('all', 'selected')),
    status               TEXT NOT NULL CHECK (status IN ('ACTIVE', 'ERROR')),
    last_error           TEXT NULL,
    connected_by         UUID NOT NULL REFERENCES member(id),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_github_installation_workspace_id ON github_installation(workspace_id);
CREATE INDEX idx_github_installation_connected_by ON github_installation(connected_by);

CREATE TABLE github_repo (
    id              UUID PRIMARY KEY,
    workspace_id    UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    installation_id UUID NOT NULL REFERENCES github_installation(id) ON DELETE CASCADE,
    github_repo_id  BIGINT NOT NULL,
    full_name       TEXT NOT NULL,
    private         BOOLEAN NOT NULL,
    default_branch  TEXT NOT NULL,
    tracked         BOOLEAN NOT NULL DEFAULT true,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_github_repo_workspace_repo UNIQUE (workspace_id, github_repo_id)
);

CREATE INDEX idx_github_repo_workspace_id ON github_repo(workspace_id);
CREATE INDEX idx_github_repo_installation_id ON github_repo(installation_id);
