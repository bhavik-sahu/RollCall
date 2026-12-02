package com.rollcall.github;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped repository for github_install_state.
 * Intentionally does NOT expose findById(id) without workspaceId.
 */
public interface GitHubInstallStateRepository extends Repository<GitHubInstallState, UUID> {

    GitHubInstallState save(GitHubInstallState state);

    Optional<GitHubInstallState> findByStateHashAndMemberId(String stateHash, UUID memberId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE GitHubInstallState s
            SET s.usedAt = :now
            WHERE s.id = :id
              AND s.workspaceId = :workspaceId
              AND s.memberId = :memberId
              AND s.usedAt IS NULL
              AND s.expiresAt > :now
            """)
    int markUsedIfValid(
            @Param("id") UUID id,
            @Param("workspaceId") UUID workspaceId,
            @Param("memberId") UUID memberId,
            @Param("now") Instant now
    );
}
