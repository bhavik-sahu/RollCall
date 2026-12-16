package com.rollcall.github;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * Tenant-scoped repository for github_repo.
 * Intentionally does NOT expose findById(id) without workspaceId.
 */
public interface GitHubRepoRepository extends Repository<GitHubRepo, UUID> {

    GitHubRepo save(GitHubRepo repo);

    Optional<GitHubRepo> findByIdAndWorkspaceIdAndTrackedTrue(UUID id, UUID workspaceId);

    List<GitHubRepo> findAllByWorkspaceIdOrderByFullNameAsc(UUID workspaceId);

    List<GitHubRepo> findAllByWorkspaceIdAndTrackedTrueOrderByFullNameAsc(UUID workspaceId);

    void deleteAllByWorkspaceId(UUID workspaceId);
}
