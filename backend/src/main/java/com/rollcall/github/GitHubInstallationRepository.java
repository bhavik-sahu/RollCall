package com.rollcall.github;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * Tenant-scoped repository for github_installation.
 * Intentionally does NOT expose findById(id) without workspaceId.
 */
public interface GitHubInstallationRepository extends Repository<GitHubInstallation, UUID> {

    GitHubInstallation save(GitHubInstallation installation);

    Optional<GitHubInstallation> findByWorkspaceId(UUID workspaceId);

    boolean existsByWorkspaceId(UUID workspaceId);

    void deleteByWorkspaceId(UUID workspaceId);
}
