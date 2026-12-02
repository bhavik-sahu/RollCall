package com.rollcall.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "github_install_state")
public class GitHubInstallState {

    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(name = "member_id", nullable = false)
    private UUID memberId;

    @Column(name = "state_hash", nullable = false, unique = true)
    private String stateHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected GitHubInstallState() {
    }

    public GitHubInstallState(
            UUID id,
            UUID workspaceId,
            UUID memberId,
            String stateHash,
            Instant expiresAt,
            Instant createdAt
    ) {
        this.id = id;
        this.workspaceId = workspaceId;
        this.memberId = memberId;
        this.stateHash = stateHash;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getWorkspaceId() {
        return workspaceId;
    }

    public UUID getMemberId() {
        return memberId;
    }

    public String getStateHash() {
        return stateHash;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}

