package com.rollcall.workspace;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/**
 * Tenant-scoped repository for workspace_member.
 * Intentionally does NOT expose findById(id) without workspaceId.
 */
public interface WorkspaceMemberRepository extends Repository<WorkspaceMember, UUID> {

    WorkspaceMember save(WorkspaceMember member);

    void delete(WorkspaceMember member);

    List<WorkspaceMember> findAllByWorkspaceIdOrderByCreatedAtAsc(UUID workspaceId);

    List<WorkspaceMember> findAllByMemberIdOrderByCreatedAtAsc(UUID memberId);

    Optional<WorkspaceMember> findByWorkspaceIdAndMemberId(UUID workspaceId, UUID memberId);

    boolean existsByWorkspaceIdAndMemberId(UUID workspaceId, UUID memberId);

    boolean existsByWorkspaceIdAndMemberIdAndRole(UUID workspaceId, UUID memberId, WorkspaceRole role);

    long countByWorkspaceIdAndRole(UUID workspaceId, WorkspaceRole role);
}
