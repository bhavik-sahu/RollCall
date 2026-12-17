package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.StandupBlockerEntry;
import com.rollcall.analysis.FlagsDtos.StandupDigestResponse;
import com.rollcall.analysis.FlagsDtos.StandupPersonGroup;
import com.rollcall.analysis.FlagsDtos.StandupPrEntry;
import com.rollcall.analysis.FlagsDtos.StandupRepoGroup;
import com.rollcall.report.ReadApiDtos.PrRef;
import com.rollcall.report.ReadApiQuerySupport;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import com.rollcall.report.ReadApiQuerySupport.DateRange;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StandupDigestService {

    private static final Duration DEFAULT_STANDUP_WINDOW = Duration.ofHours(24);

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final FlagsService flagsService;

    public StandupDigestService(
            JdbcTemplate jdbcTemplate,
            ReadApiQuerySupport querySupport,
            FlagsService flagsService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.flagsService = flagsService;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public StandupDigestResponse getStandup(UUID workspaceId, UUID repoId, Instant from, Instant to) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        DateRange range = querySupport.resolveDateRange(from, to, DEFAULT_STANDUP_WINDOW);

        if (!caller.isPm() && caller.githubId() == null) {
            return new StandupDigestResponse(range.from(), range.to(), List.of());
        }

        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());
        String repoCond = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        String authorCond = !caller.isPm() ? " AND p.author_github_id = ? " : "";

        List<Object> params = new ArrayList<>();
        params.add(fromTs);
        params.add(toTs);
        params.add(workspaceId);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        if (!caller.isPm()) {
            params.add(caller.githubId());
        }
        for (int i = 0; i < 4; i++) {
            params.add(fromTs);
            params.add(toTs);
        }

        List<StandupPrRow> prs = jdbcTemplate.query("""
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title, p.state,
                       p.merged_at, p.author_github_id, p.author_login,
                       COALESCE(m.display_name, p.author_login) AS display_name,
                       (p.merged_at BETWEEN ? AND ?) AS shipped_in_range
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                LEFT JOIN member_identity mi
                    ON mi.provider = 'github' AND mi.external_id = CAST(p.author_github_id AS TEXT)
                LEFT JOIN workspace_member wm
                    ON wm.workspace_id = p.workspace_id AND wm.member_id = mi.member_id
                LEFT JOIN member m
                    ON m.id = wm.member_id
                WHERE p.workspace_id = ? AND r.tracked = true
                  AND p.author_login NOT LIKE '%[bot]'
                """ + repoCond + authorCond + """
                  AND (
                      (p.merged_at BETWEEN ? AND ?)
                      OR (
                          p.state = 'open'
                          AND (
                              (p.created_at_gh BETWEEN ? AND ?)
                              OR (p.updated_at_gh BETWEEN ? AND ?)
                              OR EXISTS (
                                  SELECT 1 FROM pr_review rv
                                  WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                                    AND rv.submitted_at BETWEEN ? AND ?
                              )
                          )
                      )
                  )
                ORDER BY r.full_name ASC, p.author_login ASC, p.updated_at_gh DESC
                """,
                (rs, rowNum) -> {
                    long authId = rs.getLong("author_github_id");
                    Long nullableAuthId = rs.wasNull() ? null : authId;
                    return new StandupPrRow(
                            rs.getObject("id", UUID.class),
                            rs.getObject("repo_id", UUID.class),
                            rs.getString("full_name"),
                            rs.getInt("number"),
                            rs.getString("title"),
                            rs.getString("state"),
                            rs.getBoolean("shipped_in_range"),
                            nullableAuthId,
                            rs.getString("author_login"),
                            rs.getString("display_name")
                    );
                },
                params.toArray()
        );

        // Map PR flags (blockers) by prId
        List<FlagItem> activeFlags = flagsService.evaluateWorkspaceFlags(workspaceId, trackedRepoId, caller, false);
        Map<UUID, List<FlagItem>> flagsByPrId = new HashMap<>();
        for (FlagItem f : activeFlags) {
            if (f.pr() != null) {
                flagsByPrId.computeIfAbsent(f.pr().id(), ignored -> new ArrayList<>()).add(f);
            }
        }

        // Also include open PRs that have active blockers even if not updated in the 24h window
        java.util.Set<UUID> seenPrIds = new java.util.HashSet<>();
        for (StandupPrRow pr : prs) {
            seenPrIds.add(pr.id());
        }
        List<UUID> missingBlockedPrIds = flagsByPrId.keySet().stream()
                .filter(id -> !seenPrIds.contains(id))
                .toList();
        List<StandupPrRow> allPrRows = new ArrayList<>(prs);
        if (!missingBlockedPrIds.isEmpty()) {
            UUID[] idArr = missingBlockedPrIds.toArray(UUID[]::new);
            jdbcTemplate.query(
                    (java.sql.Connection con) -> {
                        var ps = con.prepareStatement("""
                                SELECT p.id, p.repo_id, r.full_name, p.number, p.title, p.state,
                                       p.author_github_id, p.author_login,
                                       COALESCE(m.display_name, p.author_login) AS display_name
                                FROM pull_request p
                                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                                LEFT JOIN member_identity mi
                                    ON mi.provider = 'github' AND mi.external_id = CAST(p.author_github_id AS TEXT)
                                LEFT JOIN workspace_member wm
                                    ON wm.workspace_id = p.workspace_id AND wm.member_id = mi.member_id
                                LEFT JOIN member m
                                    ON m.id = wm.member_id
                                WHERE p.workspace_id = ? AND p.id = ANY(?)
                                """);
                        ps.setObject(1, workspaceId);
                        ps.setArray(2, con.createArrayOf("uuid", idArr));
                        return ps;
                    },
                    rs -> {
                        long authId = rs.getLong("author_github_id");
                        Long nullableAuthId = rs.wasNull() ? null : authId;
                        allPrRows.add(new StandupPrRow(
                                rs.getObject("id", UUID.class),
                                rs.getObject("repo_id", UUID.class),
                                rs.getString("full_name"),
                                rs.getInt("number"),
                                rs.getString("title"),
                                "blocker_only",
                                false,
                                nullableAuthId,
                                rs.getString("author_login"),
                                rs.getString("display_name")
                        ));
                    }
            );
        }

        Map<UUID, RepoBuilder> repos = new LinkedHashMap<>();
        for (StandupPrRow pr : allPrRows) {
            RepoBuilder rb = repos.computeIfAbsent(pr.repoId(), id -> new RepoBuilder(id, pr.repoFullName()));
            PersonKey pk = new PersonKey(pr.authorGithubId(), pr.authorLogin(), pr.displayName());
            PersonBuilder pb = rb.people.computeIfAbsent(pk, PersonBuilder::new);
            StandupPrEntry entry = new StandupPrEntry(new PrRef(pr.id(), pr.number()), pr.title());
            if (pr.shippedInRange()) {
                pb.shipped.add(entry);
            } else if ("open".equals(pr.state())) {
                pb.inProgress.add(entry);
            }
            for (FlagItem f : flagsByPrId.getOrDefault(pr.id(), List.of())) {
                pb.blockers.add(new StandupBlockerEntry(f.rule(), f.severity(), f.detail(), f.pr(), pr.title()));
            }
        }

        List<StandupRepoGroup> repoGroups = repos.values().stream()
                .sorted(Comparator.comparing(r -> r.fullName))
                .map(rb -> new StandupRepoGroup(
                        rb.repoId,
                        rb.fullName,
                        rb.people.values().stream()
                                .sorted(Comparator.comparing(p -> p.key.login()))
                                .map(pb -> new StandupPersonGroup(
                                        pb.key.githubId(),
                                        pb.key.login(),
                                        pb.key.displayName(),
                                        pb.shipped,
                                        pb.inProgress,
                                        pb.blockers
                                ))
                                .toList()
                ))
                .toList();

        return new StandupDigestResponse(range.from(), range.to(), repoGroups);
    }

    private record StandupPrRow(
            UUID id,
            UUID repoId,
            String repoFullName,
            int number,
            String title,
            String state,
            boolean shippedInRange,
            Long authorGithubId,
            String authorLogin,
            String displayName
    ) {
    }

    private record PersonKey(Long githubId, String login, String displayName) {
    }

    private static class RepoBuilder {
        final UUID repoId;
        final String fullName;
        final Map<PersonKey, PersonBuilder> people = new LinkedHashMap<>();

        RepoBuilder(UUID repoId, String fullName) {
            this.repoId = repoId;
            this.fullName = fullName;
        }
    }

    private static class PersonBuilder {
        final PersonKey key;
        final List<StandupPrEntry> shipped = new ArrayList<>();
        final List<StandupPrEntry> inProgress = new ArrayList<>();
        final List<StandupBlockerEntry> blockers = new ArrayList<>();

        PersonBuilder(PersonKey key) {
            this.key = key;
        }
    }
}
