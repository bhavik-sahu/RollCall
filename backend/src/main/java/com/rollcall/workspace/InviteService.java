package com.rollcall.workspace;

import com.rollcall.auth.CurrentUserService;
import com.rollcall.auth.RollCallPrincipal;
import com.rollcall.common.ConflictException;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.member.Member;
import com.rollcall.member.MemberRepository;
import com.rollcall.workspace.WorkspaceDtos.AcceptInviteResponse;
import com.rollcall.workspace.WorkspaceDtos.CreateInviteRequest;
import com.rollcall.workspace.WorkspaceDtos.InviteCreatedResponse;
import com.rollcall.workspace.WorkspaceDtos.InviteSummaryResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InviteService {

    private static final Duration INVITE_TTL = Duration.ofDays(7);
    private static final Pattern GITHUB_LOGIN_PATTERN =
            Pattern.compile("^[A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38}$");

    private final InviteRepository inviteRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final MemberRepository memberRepository;
    private final CurrentUserService currentUserService;
    private final String appBaseUrl;

    public InviteService(
            InviteRepository inviteRepository,
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            MemberRepository memberRepository,
            CurrentUserService currentUserService,
            @Value("${app.base-url}") String appBaseUrl
    ) {
        this.inviteRepository = inviteRepository;
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.memberRepository = memberRepository;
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
        String normalizedLogin = normalizeAndValidateGithubLogin(request.githubLogin());
        String normalizedLabel = normalizeAndValidateLabel(request.label());

        Invite invite = new Invite(
                UUID.randomUUID(),
                workspaceId,
                request.role(),
                normalizedLogin,
                normalizedLabel,
                tokenHash,
                creatorId,
                expiresAt,
                now
        );
        inviteRepository.save(invite);

        String acceptUrl = appBaseUrl + "/#/invite/" + rawToken;

        return new InviteCreatedResponse(
                invite.getId(),
                invite.getWorkspaceId(),
                invite.getRole(),
                invite.getGithubLogin(),
                invite.getLabel(),
                invite.getExpiresAt(),
                rawToken,
                acceptUrl
        );
    }

    private static String normalizeAndValidateGithubLogin(String rawLogin) {
        if (rawLogin == null || rawLogin.isBlank()) {
            return null;
        }
        String trimmed = rawLogin.trim();
        if (trimmed.startsWith("@")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return null;
        }
        if (!GITHUB_LOGIN_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException(
                    "GitHub username must be 1-39 alphanumeric characters or single hyphens, and cannot start or end with a hyphen"
            );
        }
        return trimmed;
    }

    private static String normalizeAndValidateLabel(String rawLabel) {
        if (rawLabel == null) {
            return null;
        }
        String trimmed = rawLabel.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 60) {
            throw new IllegalArgumentException("Invite label must be at most 60 characters");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) {
                throw new IllegalArgumentException("Invite label must not contain control characters");
            }
        }
        return trimmed;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public List<InviteSummaryResponse> listPendingInvites(UUID workspaceId) {
        List<Invite> pending = inviteRepository
                .findAllByWorkspaceIdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfterOrderByCreatedAtDesc(
                        workspaceId,
                        Instant.now()
                );
        List<UUID> creatorIds = pending.stream()
                .map(Invite::getCreatedBy)
                .distinct()
                .toList();
        Map<UUID, String> creatorNames = creatorIds.isEmpty()
                ? Map.of()
                : memberRepository.findAllById(creatorIds).stream()
                        .collect(Collectors.toMap(
                                Member::getId,
                                m -> (m.getDisplayName() != null && !m.getDisplayName().isBlank())
                                        ? m.getDisplayName()
                                        : "PM"
                        ));
        return pending.stream()
                .map(inv -> new InviteSummaryResponse(
                        inv.getId(),
                        inv.getWorkspaceId(),
                        inv.getRole(),
                        inv.getGithubLogin(),
                        inv.getLabel(),
                        inv.getExpiresAt(),
                        inv.getCreatedAt(),
                        creatorNames.getOrDefault(inv.getCreatedBy(), "PM")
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
