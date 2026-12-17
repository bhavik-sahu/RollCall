package com.rollcall.report;

import com.rollcall.auth.CurrentUserService;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.github.GitHubRepo;
import com.rollcall.github.GitHubRepoRepository;
import com.rollcall.member.MemberIdentity;
import com.rollcall.member.MemberIdentityRepository;
import com.rollcall.workspace.WorkspaceMember;
import com.rollcall.workspace.WorkspaceMemberRepository;
import com.rollcall.workspace.WorkspaceRole;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ReadApiQuerySupport {

    static final int DEFAULT_LIMIT = 25;
    static final int MAX_LIMIT = 100;
    static final Duration DEFAULT_RANGE = Duration.ofDays(7);
    static final Duration MAX_RANGE = Duration.ofDays(90);

    private final CurrentUserService currentUserService;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final MemberIdentityRepository memberIdentityRepository;
    private final GitHubRepoRepository repoRepository;
    private final Clock clock;

    public ReadApiQuerySupport(
            CurrentUserService currentUserService,
            WorkspaceMemberRepository workspaceMemberRepository,
            MemberIdentityRepository memberIdentityRepository,
            GitHubRepoRepository repoRepository,
            Clock clock
    ) {
        this.currentUserService = currentUserService;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.memberIdentityRepository = memberIdentityRepository;
        this.repoRepository = repoRepository;
        this.clock = clock;
    }

    public CallerContext resolveCaller(UUID workspaceId) {
        UUID memberId = currentUserService.getCurrentMemberId();
        WorkspaceMember wm = workspaceMemberRepository.findByWorkspaceIdAndMemberId(workspaceId, memberId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        MemberIdentity identity = memberIdentityRepository
                .findByMemberIdAndProvider(memberId, MemberIdentityUpsertService.PROVIDER_GITHUB)
                .orElse(null);

        Long githubId = null;
        String login = null;
        if (identity != null) {
            login = identity.getLogin();
            try {
                githubId = Long.parseLong(identity.getExternalId());
            } catch (NumberFormatException ignored) {
                githubId = null;
            }
        }
        return new CallerContext(memberId, wm.getRole(), githubId, login);
    }

    public UUID resolveTrackedRepoId(UUID workspaceId, UUID repoId) {
        if (repoId == null) {
            return null;
        }
        GitHubRepo repo = repoRepository.findByIdAndWorkspaceIdAndTrackedTrue(repoId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Repository not found"));
        return repo.getId();
    }

    public DateRange resolveDateRange(Instant from, Instant to) {
        return resolveDateRange(from, to, DEFAULT_RANGE);
    }

    public DateRange resolveDateRange(Instant from, Instant to, Duration defaultRange) {
        Instant resolvedTo = to != null ? to : clock.instant();
        Instant resolvedFrom = from != null ? from : resolvedTo.minus(defaultRange);
        if (!resolvedFrom.isBefore(resolvedTo)) {
            throw new IllegalArgumentException("from must be before to");
        }
        if (Duration.between(resolvedFrom, resolvedTo).compareTo(MAX_RANGE) > 0) {
            throw new IllegalArgumentException("Date range must not exceed 90 days");
        }
        return new DateRange(resolvedFrom, resolvedTo);
    }

    public int resolveLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be at least 1");
        }
        return Math.min(limit, MAX_LIMIT);
    }

    public String encodeCursor(Instant ts, UUID id) {
        String raw = ts.getEpochSecond() + ":" + ts.getNano() + "|" + id;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public KeysetCursor decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(cursor);
            String raw = new String(decoded, StandardCharsets.UTF_8);
            int pipeIdx = raw.indexOf('|');
            if (pipeIdx <= 0 || pipeIdx == raw.length() - 1) {
                throw new IllegalArgumentException("Invalid cursor");
            }
            String tsPart = raw.substring(0, pipeIdx);
            int colonIdx = tsPart.indexOf(':');
            if (colonIdx <= 0 || colonIdx == tsPart.length() - 1) {
                throw new IllegalArgumentException("Invalid cursor");
            }
            long sec = Long.parseLong(tsPart.substring(0, colonIdx));
            int nano = Integer.parseInt(tsPart.substring(colonIdx + 1));
            Instant ts = Instant.ofEpochSecond(sec, nano);
            UUID id = UUID.fromString(raw.substring(pipeIdx + 1));
            return new KeysetCursor(ts, id);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid cursor");
        }
    }

    public static String escapeLike(String raw) {
        return raw.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public record CallerContext(
            UUID memberId,
            WorkspaceRole role,
            Long githubId,
            String login
    ) {
        public boolean isPm() {
            return role == WorkspaceRole.PM;
        }

        public boolean matchesAuthorParam(String authorParam) {
            if (authorParam == null || authorParam.isBlank()) {
                return true;
            }
            String trimmed = authorParam.trim();
            if (githubId != null && trimmed.equals(String.valueOf(githubId))) {
                return true;
            }
            return login != null && login.equalsIgnoreCase(trimmed);
        }
    }

    public record DateRange(Instant from, Instant to) {
    }

    public record KeysetCursor(Instant timestamp, UUID id) {
    }
}
