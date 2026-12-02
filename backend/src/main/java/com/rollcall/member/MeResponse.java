package com.rollcall.member;

import com.rollcall.workspace.WorkspaceRole;
import java.util.List;
import java.util.UUID;

public record MeResponse(
        UUID id,
        String displayName,
        String avatarUrl,
        String primaryEmail,
        String githubLogin,
        List<WorkspaceMembershipDto> workspaces
) {
    public record WorkspaceMembershipDto(
            UUID workspaceId,
            String workspaceName,
            WorkspaceRole role
    ) {
    }
}
