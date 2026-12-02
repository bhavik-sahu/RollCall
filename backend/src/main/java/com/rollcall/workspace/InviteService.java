package com.rollcall.workspace;

import com.rollcall.auth.CurrentUserService;
import com.rollcall.auth.RollCallPrincipal;
import com.rollcall.common.ConflictException;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.workspace.WorkspaceDtos.AcceptInviteResponse;
import com.rollcall.workspace.WorkspaceDtos.CreateInviteRequest;
import com.rollcall.workspace.WorkspaceDtos.InviteCreatedResponse;
import com.rollcall.workspace.WorkspaceDtos.InviteSummaryResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InviteService {

    private static final Duration INVITE_TTL = Duration.ofDays(7);

    private final InviteRepository inviteRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final CurrentUserService currentUserService;
    private final String appBaseUrl;

    public InviteService(
            InviteRepository inviteRepository,
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            CurrentUserService currentUserService,
            @Value("${app.base-url}") String appBaseUrl
    ) {
        this.inviteRepository = inviteRepository;
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.currentUserService = currentUserService;
        this.appBaseUrl = normalizeBaseUrl(appBaseUrl);
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException("app.base-url (APP_BASE_URL) must not be blank");
        }
        String trimmed = raw.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public InviteCreatedResponse createInvite(UUID workspaceId, CreateInviteRequest request) {
        UUID creatorId = currentUserService.getCurrentMemberId();
        Instant now = Instant.now();
        Instant expiresAt = now.plus(INVITE_TTL);

        String rawToken = TokenHashing.generateUrlSafeToken();
        String tokenHash = TokenHashing.sha256Hex(rawToken);
        String normalizedLogin = (request.githubLogin() != null && !request.githubLogin().isBlank())
                ? request.githubLogin().trim()
                : null;

        Invite invite = new Invite(
                UUID.randomUUID(),
                workspaceId,
                request.role(),
                normalizedLogin,
                tokenHash,
                creatorId,
                expiresAt,
                now
        );
        inviteRepository.save(invite);

        String acceptUrl = appBaseUrl + "/api/invites/accept?token=" + rawToken;

        return new InviteCreatedResponse(
                invite.getId(),
                invite.getWorkspaceId(),
                invite.getRole(),
                invite.getGithubLogin(),
                invite.getExpiresAt(),
                rawToken,
                acceptUrl
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public List<InviteSummaryResponse> listPendingInvites(UUID workspaceId) {
        return inviteRepository
                .findAllByWorkspaceIdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                        workspaceId,
                        Instant.now()
                )
                .stream()
                .map(inv -> new InviteSummaryResponse(
                        inv.getId(),
                        inv.getWorkspaceId(),
                        inv.getRole(),
                        inv.getGithubLogin(),
                        inv.getExpiresAt(),
                        inv.getCreatedAt()
                ))
                .toList();
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public void revokeInvite(UUID workspaceId, UUID inviteId) {
        Invite invite = inviteRepository.findByIdAndWorkspaceId(inviteId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));
        if (invite.getRevokedAt() == null) {
            invite.setRevokedAt(Instant.now());
            inviteRepository.save(invite);
        }
    }

    @Transactional
    public AcceptInviteResponse acceptInvite(String rawToken) {
        Instant now = Instant.now();
        String tokenHash = TokenHashing.sha256Hex(rawToken);

        // Return the same generic 404 for unknown, expired, revoked, or already-accepted tokens.
        Invite invite = inviteRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Invalid or expired invite"));

        if (invite.getRevokedAt() != null
                || invite.getAcceptedAt() != null
                || !invite.getExpiresAt().isAfter(now)) {
            throw new ResourceNotFoundException("Invalid or expired invite");
        }

        RollCallPrincipal principal = currentUserService.getCurrentPrincipal();

        if (invite.getGithubLogin() != null && !invite.getGithubLogin().isBlank()) {
            if (principal.getGithubLogin() == null
                    || !invite.getGithubLogin().equalsIgnoreCase(principal.getGithubLogin())) {
                // Return the same generic 404 so invite tokens and restrictions cannot be probed.
                throw new ResourceNotFoundException("Invalid or expired invite");
            }
        }

        if (workspaceMemberRepository.existsByWorkspaceIdAndMemberId(invite.getWorkspaceId(), principal.getMemberId())) {
            throw new ConflictException("You are already a member of this workspace");
        }

        int updated = inviteRepository.markAcceptedIfPending(invite.getId(), principal.getMemberId(), now);
        if (updated == 0) {
            throw new ResourceNotFoundException("Invalid or expired invite");
        }

        WorkspaceMember membership = new WorkspaceMember(
                UUID.randomUUID(),
                invite.getWorkspaceId(),
                principal.getMemberId(),
                invite.getRole(),
                now
        );
        workspaceMemberRepository.save(membership);

        Workspace workspace = workspaceRepository.findById(invite.getWorkspaceId())
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        return new AcceptInviteResponse(
                workspace.getId(),
                workspace.getName(),
                membership.getRole()
        );
    }
}
