package com.rollcall.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "github_installation")
public class GitHubInstallation {

    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false, unique = true)
    private UUID workspaceId;

    @Column(name = "installation_id", nullable = false, unique = true)
    private long installationId;

    @Column(name = "account_login", nullable = false)
    private String accountLogin;

    @Column(name = "account_id", nullable = false)
    private long accountId;

    @Column(name = "account_type", nullable = false)
    private String accountType;

    @Column(name = "repository_selection", nullable = false)
    private String repositorySelection;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "connected_by", nullable = false)
    private UUID connectedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GitHubInstallation() {
    }

    public GitHubInstallation(
            UUID id,
            UUID workspaceId,
            long installationId,
            String accountLogin,
            long accountId,
            String accountType,
            String repositorySelection,
            String status,
            String lastError,
            UUID connectedBy,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.workspaceId = workspaceId;
        this.installationId = installationId;
        this.accountLogin = accountLogin;
        this.accountId = accountId;
        this.accountType = accountType;
        this.repositorySelection = repositorySelection;
        this.status = status;
        this.lastError = lastError;
        this.connectedBy = connectedBy;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getWorkspaceId() {
        return workspaceId;
    }

    public long getInstallationId() {
        return installationId;
    }

    public String getAccountLogin() {
        return accountLogin;
    }

    public long getAccountId() {
        return accountId;
    }

    public String getAccountType() {
        return accountType;
    }

    public String getRepositorySelection() {
        return repositorySelection;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public UUID getConnectedBy() {
        return connectedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
