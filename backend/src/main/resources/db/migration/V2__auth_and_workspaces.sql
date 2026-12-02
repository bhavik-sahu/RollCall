-- V2__auth_and_workspaces.sql
-- Global member identities, multi-tenant workspaces, memberships, and hashed invites.
-- All timestamps are UTC (TIMESTAMPTZ).

-- Global identity table (no workspace_id)
CREATE TABLE member (
    id            UUID PRIMARY KEY,
    display_name  TEXT NOT NULL,
    avatar_url    TEXT,
    primary_email TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Global external identity links (no workspace_id)
CREATE TABLE member_identity (
    id          UUID PRIMARY KEY,
    member_id   UUID NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    provider    TEXT NOT NULL,
    external_id TEXT NOT NULL,
    login       TEXT NOT NULL,
    email       TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_member_identity_provider_external UNIQUE (provider, external_id)
);

CREATE INDEX idx_member_identity_member_id ON member_identity(member_id);

-- Workspaces (tenants)
CREATE TABLE workspace (
    id         UUID PRIMARY KEY,
    name       TEXT NOT NULL,
    created_by UUID NOT NULL REFERENCES member(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_workspace_created_by ON workspace(created_by);

-- Tenant-scoped workspace memberships
CREATE TABLE workspace_member (
    id           UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    member_id    UUID NOT NULL REFERENCES member(id) ON DELETE CASCADE,
    role         TEXT NOT NULL CHECK (role IN ('PM', 'DEVELOPER')),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_workspace_member_workspace_member UNIQUE (workspace_id, member_id)
);

CREATE INDEX idx_workspace_member_workspace_id ON workspace_member(workspace_id);
CREATE INDEX idx_workspace_member_member_id ON workspace_member(member_id);

-- Tenant-scoped workspace invites (stores only SHA-256 hash of raw token)
CREATE TABLE invite (
    id           UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    role         TEXT NOT NULL CHECK (role IN ('PM', 'DEVELOPER')),
    github_login TEXT NULL,
    token_hash   TEXT NOT NULL UNIQUE,
    created_by   UUID NOT NULL REFERENCES member(id),
    expires_at   TIMESTAMPTZ NOT NULL,
    accepted_by  UUID NULL REFERENCES member(id),
    accepted_at  TIMESTAMPTZ NULL,
    revoked_at   TIMESTAMPTZ NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_invite_workspace_id ON invite(workspace_id);
CREATE INDEX idx_invite_created_by ON invite(created_by);
CREATE INDEX idx_invite_accepted_by ON invite(accepted_by);
