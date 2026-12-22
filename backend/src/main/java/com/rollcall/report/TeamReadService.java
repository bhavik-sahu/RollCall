package com.rollcall.report;

import com.rollcall.report.ReadApiDtos.ContributorCounts;
import com.rollcall.report.ReadApiDtos.RepoRef;
import com.rollcall.report.ReadApiDtos.RepoSummaryItem;
import com.rollcall.report.ReadApiDtos.TeamContributorDev;
import com.rollcall.report.ReadApiDtos.TeamContributorPm;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import com.rollcall.report.ReadApiQuerySupport.DateRange;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamReadService {

    static final int TEAM_CAP = 200;

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final Clock clock;

    public TeamReadService(JdbcTemplate jdbcTemplate, ReadApiQuerySupport querySupport, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public List<?> getTeam(UUID workspaceId, UUID repoId, Instant from, Instant to) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        DateRange range = querySupport.resolveDateRange(from, to);

        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());

        String repoClausePr = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        String repoClauseCommit = trackedRepoId != null ? " AND c.repo_id = ? " : "";
        String repoClauseReview = trackedRepoId != null ? " AND p.repo_id = ? " : "";

        String sql = """
                WITH pr_agg AS (
                    SELECT p.author_github_id AS github_id,
                           MAX(p.author_login) AS login,
                           COUNT(*) FILTER (WHERE p.created_at_gh >= ? AND p.created_at_gh <= ?) AS prs_opened,
                           COUNT(*) FILTER (WHERE p.merged_at >= ? AND p.merged_at <= ?) AS prs_merged,
                           COUNT(*) FILTER (WHERE p.state = 'open') AS open_prs,
                           MAX(GREATEST(
                               CASE WHEN p.created_at_gh BETWEEN ? AND ? THEN p.created_at_gh END,
                               CASE WHEN p.updated_at_gh BETWEEN ? AND ? THEN p.updated_at_gh END,
                               CASE WHEN p.merged_at BETWEEN ? AND ? THEN p.merged_at END,
                               CASE WHEN p.closed_at BETWEEN ? AND ? THEN p.closed_at END
                           )) AS last_pr_at
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true
                      AND p.author_github_id IS NOT NULL
                      AND p.author_login NOT LIKE '%[bot]'
                """ + repoClausePr + """
                      AND (
                          (p.created_at_gh BETWEEN ? AND ?)
                          OR (p.updated_at_gh BETWEEN ? AND ?)
                          OR (p.merged_at BETWEEN ? AND ?)
                          OR (p.closed_at BETWEEN ? AND ?)
                      )
                    GROUP BY p.author_github_id
                ),
                open_pr_counts AS (
                    SELECT p.author_github_id AS github_id,
                           COUNT(*) AS open_prs
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true
                      AND p.state = 'open'
                      AND p.author_github_id IS NOT NULL
                      AND p.author_login NOT LIKE '%[bot]'
                """ + repoClausePr + """
                    GROUP BY p.author_github_id
                ),
                commit_agg AS (
                    SELECT c.author_github_id AS github_id,
                           MAX(COALESCE(c.author_login, c.author_name)) AS login,
                           COUNT(*) AS commits,
                           MAX(c.committed_at) AS last_commit_at
                    FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true
                      AND c.author_github_id IS NOT NULL
                      AND COALESCE(c.author_login, '') NOT LIKE '%[bot]'
                      AND c.committed_at BETWEEN ? AND ?
                """ + repoClauseCommit + """
                    GROUP BY c.author_github_id
                ),
                review_agg AS (
                    SELECT rv.reviewer_github_id AS github_id,
                           MAX(rv.reviewer_login) AS login,
                           COUNT(*) AS reviews_given,
                           MAX(rv.submitted_at) AS last_review_at
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true
                      AND rv.reviewer_github_id IS NOT NULL
                      AND rv.reviewer_login NOT LIKE '%[bot]'
                      AND rv.submitted_at BETWEEN ? AND ?
                """ + repoClauseReview + """
                    GROUP BY rv.reviewer_github_id
                ),
                all_ids AS (
                    SELECT github_id, login FROM pr_agg
                    UNION
                    SELECT github_id, login FROM commit_agg
                    UNION
                    SELECT github_id, login FROM review_agg
                ),
                combined AS (
                    SELECT a.github_id,
                           MAX(a.login) AS login,
                           COALESCE(MAX(pa.prs_opened), 0) AS prs_opened,
                           COALESCE(MAX(pa.prs_merged), 0) AS prs_merged,
                           COALESCE(MAX(ra.reviews_given), 0) AS reviews_given,
                           COALESCE(MAX(ca.commits), 0) AS commits,
                           COALESCE(MAX(opc.open_prs), 0) AS open_prs,
                           GREATEST(MAX(pa.last_pr_at), MAX(ca.last_commit_at), MAX(ra.last_review_at)) AS last_activity_at
                    FROM all_ids a
                    LEFT JOIN pr_agg pa ON pa.github_id = a.github_id
                    LEFT JOIN open_pr_counts opc ON opc.github_id = a.github_id
                    LEFT JOIN commit_agg ca ON ca.github_id = a.github_id
                    LEFT JOIN review_agg ra ON ra.github_id = a.github_id
                    GROUP BY a.github_id
                )
                SELECT c.github_id, c.login,
                       COALESCE(m.display_name, c.login) AS display_name,
                       m.avatar_url,
                       (wm.member_id IS NOT NULL) AS member_linked,
                       wm.role AS workspace_role,
                       c.prs_opened, c.prs_merged, c.reviews_given, c.commits, c.open_prs,
                       c.last_activity_at
                FROM combined c
                LEFT JOIN member_identity mi
                    ON mi.provider = 'github' AND mi.external_id = CAST(c.github_id AS TEXT)
                LEFT JOIN workspace_member wm
                    ON wm.workspace_id = ? AND wm.member_id = mi.member_id
                LEFT JOIN member m
                    ON m.id = wm.member_id
                ORDER BY c.last_activity_at DESC NULLS LAST, c.login ASC
                LIMIT ?
                """;

        List<Object> params = new ArrayList<>();
        // pr_agg: 6 pairs of (fromTs, toTs) for SELECT + 1 workspaceId + optional repoId + 4 pairs for WHERE
        for (int i = 0; i < 6; i++) {
            params.add(fromTs);
            params.add(toTs);
        }
        params.add(workspaceId);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        for (int i = 0; i < 4; i++) {
            params.add(fromTs);
            params.add(toTs);
        }
        // open_pr_counts
        params.add(workspaceId);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        // commit_agg
        params.add(workspaceId);
        params.add(fromTs);
        params.add(toTs);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        // review_agg
        params.add(workspaceId);
        params.add(fromTs);
        params.add(toTs);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        // outer join wm.workspace_id + LIMIT
        params.add(workspaceId);
        params.add(TEAM_CAP);

        List<TeamRow> rows = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new TeamRow(
                        rs.getLong("github_id"),
                        rs.getString("login"),
                        rs.getString("display_name"),
                        rs.getString("avatar_url"),
                        rs.getBoolean("member_linked"),
                        rs.getString("workspace_role"),
                        rs.getInt("prs_opened"),
                        rs.getInt("prs_merged"),
                        rs.getInt("reviews_given"),
                        rs.getInt("commits"),
                        rs.getInt("open_prs"),
                        rs.getTimestamp("last_activity_at") != null
                                ? rs.getTimestamp("last_activity_at").toInstant()
                                : null
                ),
                params.toArray()
        );

        if (rows.isEmpty()) {
            return List.of();
        }

        Map<Long, List<RepoRef>> reposByGithubId = fetchActiveReposBatch(
                workspaceId, trackedRepoId, fromTs, toTs,
                rows.stream().map(TeamRow::githubId).toList()
        );

        Instant now = clock.instant();
        if (caller.isPm()) {
            List<TeamContributorPm> pmList = new ArrayList<>(rows.size());
            for (TeamRow r : rows) {
                long daysSince = r.lastActivityAt() != null
                        ? Math.max(0, ChronoUnit.DAYS.between(r.lastActivityAt(), now))
                        : 0;
                pmList.add(new TeamContributorPm(
                        r.githubId(),
                        r.login(),
                        r.displayName(),
                        r.avatarUrl(),
                        r.memberLinked(),
                        r.workspaceRole(),
                        reposByGithubId.getOrDefault(r.githubId(), List.of()),
                        r.lastActivityAt(),
                        new ContributorCounts(r.prsOpened(), r.prsMerged(), r.reviewsGiven(), r.commits(), r.openPrs()),
                        daysSince
                ));
            }
            return pmList;
        }

        List<TeamContributorDev> devList = new ArrayList<>(rows.size());
        for (TeamRow r : rows) {
            devList.add(new TeamContributorDev(
                    r.githubId(),
                    r.login(),
                    r.displayName(),
                    r.avatarUrl(),
                    reposByGithubId.getOrDefault(r.githubId(), List.of())
            ));
        }
        return devList;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public List<RepoSummaryItem> getRepoSummaries(UUID workspaceId, UUID repoId, Instant from, Instant to) {
        querySupport.resolveCaller(workspaceId);
        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        DateRange range = querySupport.resolveDateRange(from, to);
        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());
        String repoCond = trackedRepoId != null ? " AND r.id = ? " : "";

        String sql = """
                SELECT r.id,
                       r.full_name,
                       (SELECT COUNT(*) FROM pull_request p
                        WHERE p.workspace_id = r.workspace_id AND p.repo_id = r.id
                          AND p.state = 'open') AS open_prs,
                       (SELECT COUNT(*) FROM pull_request p
                        WHERE p.workspace_id = r.workspace_id AND p.repo_id = r.id
                          AND p.merged_at BETWEEN ? AND ?) AS merged_in_range,
                       (SELECT COUNT(*) FROM pull_request p
                        WHERE p.workspace_id = r.workspace_id AND p.repo_id = r.id
                          AND p.state = 'open' AND p.draft = false
                          AND NOT EXISTS (
                              SELECT 1 FROM pr_review rv
                              WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                          )) AS waiting_for_review,
                       (SELECT COUNT(*) FROM pull_request p
                        WHERE p.workspace_id = r.workspace_id AND p.repo_id = r.id
                          AND p.state = 'open' AND p.head_sha <> ''
                          AND EXISTS (
                              SELECT 1 FROM check_run cr
                              WHERE cr.workspace_id = p.workspace_id AND cr.repo_id = p.repo_id
                                AND cr.head_sha = p.head_sha
                                AND LOWER(COALESCE(cr.conclusion, '')) IN ('failure', 'timed_out', 'cancelled', 'action_required', 'startup_failure')
                          )) AS failing_ci,
                       (SELECT COUNT(DISTINCT contrib.github_id)
                        FROM (
                            SELECT p.author_github_id AS github_id
                            FROM pull_request p
                            WHERE p.workspace_id = r.workspace_id AND p.repo_id = r.id
                              AND p.author_github_id IS NOT NULL
                              AND p.author_login NOT LIKE '%[bot]'
                              AND (
                                  (p.created_at_gh BETWEEN ? AND ?)
                                  OR (p.updated_at_gh BETWEEN ? AND ?)
                                  OR (p.merged_at BETWEEN ? AND ?)
                                  OR (p.closed_at BETWEEN ? AND ?)
                              )
                            UNION
                            SELECT c.author_github_id AS github_id
                            FROM commit c
                            WHERE c.workspace_id = r.workspace_id AND c.repo_id = r.id
                              AND c.author_github_id IS NOT NULL
                              AND COALESCE(c.author_login, '') NOT LIKE '%[bot]'
                              AND c.committed_at BETWEEN ? AND ?
                            UNION
                            SELECT rv.reviewer_github_id AS github_id
                            FROM pr_review rv
                            JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                            WHERE rv.workspace_id = r.workspace_id AND p.repo_id = r.id
                              AND rv.reviewer_github_id IS NOT NULL
                              AND rv.reviewer_login NOT LIKE '%[bot]'
                              AND rv.submitted_at BETWEEN ? AND ?
                        ) contrib) AS contributors_count
                FROM github_repo r
                WHERE r.workspace_id = ? AND r.tracked = true
                """ + repoCond + """
                ORDER BY r.full_name ASC
                """;

        List<Object> params = new ArrayList<>();
        // merged_in_range
        params.add(fromTs);
        params.add(toTs);
        // contributors_count: 4 PR pairs + 1 commit pair + 1 review pair = 6 pairs
        for (int i = 0; i < 6; i++) {
            params.add(fromTs);
            params.add(toTs);
        }
        params.add(workspaceId);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }

        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new RepoSummaryItem(
                        rs.getObject("id", UUID.class),
                        rs.getString("full_name"),
                        rs.getInt("open_prs"),
                        rs.getInt("merged_in_range"),
                        rs.getInt("waiting_for_review"),
                        rs.getInt("failing_ci"),
                        rs.getInt("contributors_count")
                ),
                params.toArray()
        );
    }

    Map<Long, List<RepoRef>> fetchActiveReposBatch(
            UUID workspaceId,
            UUID trackedRepoId,
            Timestamp fromTs,
            Timestamp toTs,
            List<Long> githubIds
    ) {
        if (githubIds.isEmpty()) {
            return Map.of();
        }
        Long[] idArr = githubIds.toArray(Long[]::new);
        String repoFilterP = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        String repoFilterC = trackedRepoId != null ? " AND c.repo_id = ? " : "";

        String sql = """
                SELECT DISTINCT act.github_id, r.id AS repo_id, r.full_name
                FROM (
                    SELECT p.author_github_id AS github_id, p.repo_id
                    FROM pull_request p
                    WHERE p.workspace_id = ?
                      AND p.author_github_id = ANY(?)
                """ + repoFilterP + """
                      AND (
                          (p.created_at_gh BETWEEN ? AND ?)
                          OR (p.updated_at_gh BETWEEN ? AND ?)
                          OR (p.merged_at BETWEEN ? AND ?)
                          OR (p.closed_at BETWEEN ? AND ?)
                      )
                    UNION
                    SELECT c.author_github_id AS github_id, c.repo_id
                    FROM commit c
                    WHERE c.workspace_id = ?
                      AND c.author_github_id = ANY(?)
                """ + repoFilterC + """
                      AND c.committed_at BETWEEN ? AND ?
                    UNION
                    SELECT rv.reviewer_github_id AS github_id, p.repo_id
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    WHERE rv.workspace_id = ?
                      AND rv.reviewer_github_id = ANY(?)
                """ + repoFilterP + """
                      AND rv.submitted_at BETWEEN ? AND ?
                ) act
                JOIN github_repo r ON r.id = act.repo_id AND r.workspace_id = ? AND r.tracked = true
                ORDER BY r.full_name ASC
                """;

        Map<Long, List<RepoRef>> map = new HashMap<>();
        jdbcTemplate.query(
                (Connection con) -> {
                    Array sqlIds = con.createArrayOf("bigint", idArr);
                    var ps = con.prepareStatement(sql);
                    int idx = 1;
                    // PR branch
                    ps.setObject(idx++, workspaceId);
                    ps.setArray(idx++, sqlIds);
                    if (trackedRepoId != null) {
                        ps.setObject(idx++, trackedRepoId);
                    }
                    for (int i = 0; i < 4; i++) {
                        ps.setTimestamp(idx++, fromTs);
                        ps.setTimestamp(idx++, toTs);
                    }
                    // Commit branch
                    ps.setObject(idx++, workspaceId);
                    ps.setArray(idx++, sqlIds);
                    if (trackedRepoId != null) {
                        ps.setObject(idx++, trackedRepoId);
                    }
                    ps.setTimestamp(idx++, fromTs);
                    ps.setTimestamp(idx++, toTs);
                    // Review branch
                    ps.setObject(idx++, workspaceId);
                    ps.setArray(idx++, sqlIds);
                    if (trackedRepoId != null) {
                        ps.setObject(idx++, trackedRepoId);
                    }
                    ps.setTimestamp(idx++, fromTs);
                    ps.setTimestamp(idx++, toTs);
                    // Outer join
                    ps.setObject(idx++, workspaceId);
                    return ps;
                },
                rs -> {
                    long ghId = rs.getLong("github_id");
                    map.computeIfAbsent(ghId, ignored -> new ArrayList<>())
                            .add(new RepoRef(rs.getObject("repo_id", UUID.class), rs.getString("full_name")));
                }
        );
        return map;
    }

    private record TeamRow(
            long githubId,
            String login,
            String displayName,
            String avatarUrl,
            boolean memberLinked,
            String workspaceRole,
            int prsOpened,
            int prsMerged,
            int reviewsGiven,
            int commits,
            int openPrs,
            Instant lastActivityAt
    ) {
    }
}
