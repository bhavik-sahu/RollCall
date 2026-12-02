package com.rollcall.auth;

import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.workspace.WorkspaceMemberRepository;
import com.rollcall.workspace.WorkspaceRole;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component("workspaceAccess")
public class WorkspaceAccess {

    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final CurrentUserService currentUserService;

    public WorkspaceAccess(
            WorkspaceMemberRepository workspaceMemberRepository,
            CurrentUserService currentUserService
    ) {
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.currentUserService = currentUserService;
    }

    /**
     * Enforces tenant isolation: non-members receive 404 (not 403) so workspace existence is never revealed.
     */
    public boolean isMember(UUID workspaceId) {
        UUID memberId = currentUserService.getCurrentMemberId();
        if (!workspaceMemberRepository.existsByWorkspaceIdAndMemberId(workspaceId, memberId)) {
            throw new ResourceNotFoundException("Workspace not found");
        }
        return true;
    }

    /**
     * Checks membership first (404 if non-member), then checks role (false -> 403 if insufficient role).
     */
    public boolean hasRole(UUID workspaceId, String role) {
        isMember(workspaceId);
        UUID memberId = currentUserService.getCurrentMemberId();
        WorkspaceRole requiredRole = WorkspaceRole.valueOf(role);
        return workspaceMemberRepository.existsByWorkspaceIdAndMemberIdAndRole(workspaceId, memberId, requiredRole);
    }
}
