package com.rollcall.member;

import com.rollcall.auth.CurrentUserService;
import com.rollcall.auth.RollCallPrincipal;
import com.rollcall.workspace.Workspace;
import com.rollcall.workspace.WorkspaceMember;
import com.rollcall.workspace.WorkspaceMemberRepository;
import com.rollcall.workspace.WorkspaceRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeService {

    private final CurrentUserService currentUserService;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceRepository workspaceRepository;

    public MeService(
            CurrentUserService currentUserService,
            WorkspaceMemberRepository workspaceMemberRepository,
            WorkspaceRepository workspaceRepository
    ) {
        this.currentUserService = currentUserService;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.workspaceRepository = workspaceRepository;
    }

    @Transactional(readOnly = true)
    public MeResponse getCurrentMemberProfile() {
        RollCallPrincipal principal = currentUserService.getCurrentPrincipal();
        List<WorkspaceMember> memberships =
                workspaceMemberRepository.findAllByMemberIdOrderByCreatedAtAsc(principal.getMemberId());

        List<UUID> workspaceIds = memberships.stream()
                .map(WorkspaceMember::getWorkspaceId)
                .toList();

        Map<UUID, Workspace> workspacesById = workspaceRepository.findAllById(workspaceIds).stream()
                .collect(Collectors.toMap(Workspace::getId, Function.identity()));

        List<MeResponse.WorkspaceMembershipDto> workspaceDtos = memberships.stream()
                .map(m -> {
                    Workspace ws = workspacesById.get(m.getWorkspaceId());
                    String name = ws != null ? ws.getName() : "Unknown";
                    return new MeResponse.WorkspaceMembershipDto(m.getWorkspaceId(), name, m.getRole());
                })
                .toList();

        return new MeResponse(
                principal.getMemberId(),
                principal.getDisplayName(),
                principal.getAvatarUrl(),
                principal.getPrimaryEmail(),
                principal.getGithubLogin(),
                workspaceDtos
        );
    }
}
