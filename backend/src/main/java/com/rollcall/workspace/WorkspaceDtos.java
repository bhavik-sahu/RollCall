package com.rollcall.workspace;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class WorkspaceDtos {

    private WorkspaceDtos() {
    }

    public record CreateWorkspaceRequest(
            @NotBlank(message = "Workspace name is required")
            @Size(max = 100, message = "Workspace name must be at most 100 characters")
            String name
    ) {
    }

    public record WorkspaceResponse(
            UUID id,
            String name,
            UUID createdBy,
            Instant createdAt,
            WorkspaceRole role
    ) {
    }

    public record WorkspaceMemberResponse(
            UUID memberId,
            String displayName,
            String avatarUrl,
            String githubLogin,
            WorkspaceRole role,
            Instant joinedAt
    ) {
    }

    public record UpdateMemberRoleRequest(
            @NotNull(message = "Role is required")
            WorkspaceRole role
    ) {
    }

    public record CreateInviteRequest(
            @NotNull(message = "Role is required")
            WorkspaceRole role,
            @Size(max = 100, message = "GitHub login must be at most 100 characters")
            String githubLogin,
            @Size(max = 200, message = "Label must be at most 200 characters")
            String label
    ) {
        public CreateInviteRequest(WorkspaceRole role, String githubLogin) {
            this(role, githubLogin, null);
        }
    }

    public record InviteCreatedResponse(
            UUID id,
            UUID workspaceId,
            WorkspaceRole role,
            String githubLogin,
            String label,
            Instant expiresAt,
            String token,
            String acceptUrl
    ) {
    }

    public record InviteSummaryResponse(
            UUID id,
            UUID workspaceId,
            WorkspaceRole role,
            String githubLogin,
            String label,
            Instant expiresAt,
            Instant createdAt,
            String createdBy
    ) {
    }

    public record AcceptInviteRequest(
            @NotBlank(message = "Invite token is required")
            String token
    ) {
    }

    public record AcceptInviteResponse(
            UUID workspaceId,
            String workspaceName,
            WorkspaceRole role
    ) {
    }
}
