package com.rollcall.workspace;

import com.rollcall.auth.CurrentUserService;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.common.ConflictException;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.member.Member;
import com.rollcall.member.MemberIdentity;
import com.rollcall.member.MemberIdentityRepository;
import com.rollcall.member.MemberRepository;
import com.rollcall.workspace.WorkspaceDtos.UpdateMemberRoleRequest;
import com.rollcall.workspace.WorkspaceDtos.WorkspaceMemberResponse;
import com.rollcall.workspace.WorkspaceDtos.WorkspaceResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final MemberRepository memberRepository;
    private final MemberIdentityRepository memberIdentityRepository;
    private final CurrentUserService currentUserService;

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            MemberRepository memberRepository,
            MemberIdentityRepository memberIdentityRepository,
            CurrentUserService currentUserService
    ) {
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.memberRepository = memberRepository;
        this.memberIdentityRepository = memberIdentityRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public WorkspaceResponse createWorkspace(String name) {
        UUID creatorId = currentUserService.getCurrentMemberId();
        Instant now = Instant.now();

        Workspace workspace = new Workspace(UUID.randomUUID(), name.trim(), creatorId, now);
        workspaceRepository.save(workspace);

        WorkspaceMember membership = new WorkspaceMember(
                UUID.randomUUID(),
                workspace.getId(),
                creatorId,
                WorkspaceRole.PM,
                now
        );
        workspaceMemberRepository.save(membership);

        return new WorkspaceResponse(
                workspace.getId(),
                workspace.getName(),
                workspace.getCreatedBy(),
                workspace.getCreatedAt(),
                WorkspaceRole.PM
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public WorkspaceResponse getWorkspace(UUID workspaceId) {
        UUID memberId = currentUserService.getCurrentMemberId();
        Workspace workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        WorkspaceMember membership = workspaceMemberRepository
                .findByWorkspaceIdAndMemberId(workspaceId, memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        return new WorkspaceResponse(
                workspace.getId(),
                workspace.getName(),
                workspace.getCreatedBy(),
                workspace.getCreatedAt(),
                membership.getRole()
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public List<WorkspaceMemberResponse> listMembers(UUID workspaceId) {
        List<WorkspaceMember> memberships = workspaceMemberRepository.findAllByWorkspaceIdOrderByCreatedAtAsc(workspaceId);
        List<UUID> memberIds = memberships.stream().map(WorkspaceMember::getMemberId).toList();

        Map<UUID, Member> membersById = memberRepository.findAllById(memberIds).stream()
                .collect(Collectors.toMap(Member::getId, Function.identity()));

        return memberships.stream()
                .map(wm -> {
                    Member m = membersById.get(wm.getMemberId());
                    String githubLogin = memberIdentityRepository
                            .findByMemberIdAndProvider(wm.getMemberId(), MemberIdentityUpsertService.PROVIDER_GITHUB)
                            .map(MemberIdentity::getLogin)
                            .orElse(null);
                    return new WorkspaceMemberResponse(
                            wm.getMemberId(),
                            m != null ? m.getDisplayName() : "Unknown",
                            m != null ? m.getAvatarUrl() : null,
                            githubLogin,
                            wm.getRole(),
                            wm.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public WorkspaceMemberResponse updateMemberRole(UUID workspaceId, UUID targetMemberId, UpdateMemberRoleRequest req) {
        workspaceRepository.findByIdForUpdate(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        WorkspaceMember membership = workspaceMemberRepository
                .findByWorkspaceIdAndMemberId(workspaceId, targetMemberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found in workspace"));

        if (membership.getRole() == WorkspaceRole.PM && req.role() != WorkspaceRole.PM) {
            long pmCount = workspaceMemberRepository.countByWorkspaceIdAndRole(workspaceId, WorkspaceRole.PM);
            if (pmCount <= 1) {
                throw new ConflictException("Cannot demote the last PM in a workspace");
            }
        }

        membership.setRole(req.role());
        workspaceMemberRepository.save(membership);

        Member member = memberRepository.findById(targetMemberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        String githubLogin = memberIdentityRepository
                .findByMemberIdAndProvider(targetMemberId, MemberIdentityUpsertService.PROVIDER_GITHUB)
                .map(MemberIdentity::getLogin)
                .orElse(null);

        return new WorkspaceMemberResponse(
                targetMemberId,
                member.getDisplayName(),
                member.getAvatarUrl(),
                githubLogin,
                membership.getRole(),
                membership.getCreatedAt()
        );
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public void removeMember(UUID workspaceId, UUID targetMemberId) {
        workspaceRepository.findByIdForUpdate(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        WorkspaceMember membership = workspaceMemberRepository
                .findByWorkspaceIdAndMemberId(workspaceId, targetMemberId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found in workspace"));

        if (membership.getRole() == WorkspaceRole.PM) {
            long pmCount = workspaceMemberRepository.countByWorkspaceIdAndRole(workspaceId, WorkspaceRole.PM);
            if (pmCount <= 1) {
                throw new ConflictException("Cannot remove the last PM from a workspace");
            }
        }

        workspaceMemberRepository.delete(membership);
    }
}
