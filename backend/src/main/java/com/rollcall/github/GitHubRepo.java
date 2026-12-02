package com.rollcall.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "github_repo")
public class GitHubRepo {

    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(name = "installation_id", nullable = false)
    private UUID installationId;

    @Column(name = "github_repo_id", nullable = false)
    private long githubRepoId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "private", nullable = false)
    private boolean isPrivate;

    @Column(name = "default_branch", nullable = false)
    private String defaultBranch;

    @Column(name = "tracked", nullable = false)
    private boolean tracked;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GitHubRepo() {
    }

    public GitHubRepo(
            UUID id,
            UUID workspaceId,
            UUID installationId,
            long githubRepoId,
            String fullName,
            boolean isPrivate,
            String defaultBranch,
            boolean tracked,
            Instant createdAt,
            Instant updatedAt
    ) {
        this.id = id;
        this.workspaceId = workspaceId;
        this.installationId = installationId;
        this.githubRepoId = githubRepoId;
        this.fullName = fullName;
        this.isPrivate = isPrivate;
        this.defaultBranch = defaultBranch;
        this.tracked = tracked;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getWorkspaceId() {
        return workspaceId;
    }

    public UUID getInstallationId() {
        return installationId;
    }

    public long getGithubRepoId() {
        return githubRepoId;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public boolean isPrivate() {
        return isPrivate;
    }

    public void setPrivate(boolean aPrivate) {
        isPrivate = aPrivate;
    }

    public String getDefaultBranch() {
        return defaultBranch;
    }

    public void setDefaultBranch(String defaultBranch) {
        this.defaultBranch = defaultBranch;
    }

    public boolean isTracked() {
        return tracked;
    }

    public void setTracked(boolean tracked) {
        this.tracked = tracked;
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

