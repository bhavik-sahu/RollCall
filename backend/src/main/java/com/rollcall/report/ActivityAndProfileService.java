package com.rollcall.report;

import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.report.ReadApiDtos.ActivityItem;
import com.rollcall.report.ReadApiDtos.ActorRef;
import com.rollcall.report.ReadApiDtos.ContributorCounts;
import com.rollcall.report.ReadApiDtos.CursorPage;
import com.rollcall.report.ReadApiDtos.DeveloperProfileHeader;
import com.rollcall.report.ReadApiDtos.DeveloperProfileResponse;
import com.rollcall.report.ReadApiDtos.DeveloperReviewItem;
import com.rollcall.report.ReadApiDtos.PrRef;
import com.rollcall.report.ReadApiDtos.PullRequestItem;
import com.rollcall.report.ReadApiDtos.RepoRef;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import com.rollcall.report.ReadApiQuerySupport.DateRange;
import com.rollcall.report.ReadApiQuerySupport.KeysetCursor;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActivityAndProfileService {

    private static final Set<String> VALID_ACTIVITY_TYPES = Set.of(
            "commit", "pr_opened", "pr_merged", "pr_closed", "review"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final PullRequestReadService prReadService;
    private final TeamReadService teamReadService;

    public ActivityAndProfileService(
            JdbcTemplate jdbcTemplate,
            ReadApiQuerySupport querySupport,
            PullRequestReadService prReadService,
            TeamReadService teamReadService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.prReadService = prReadService;
        this.teamReadService = teamReadService;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public CursorPage<ActivityItem> getActivity(
            UUID workspaceId,
            UUID repoId,
            String author,
            String type,
            Instant from,
            Instant to,
            String cursor,
            Integer limit
    ) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        DateRange range = querySupport.resolveDateRange(from, to);
        int resolvedLimit = querySupport.resolveLimit(limit);
        KeysetCursor keyset = querySupport.decodeCursor(cursor);

        String normalizedType = normalizeType(type);
        if (!caller.isPm() && author != null && !author.isBlank() && !caller.matchesAuthorParam(author)) {
            throw new ResourceNotFoundException("Activity not found");
        }

        return queryActivityFeed(
                workspaceId,
                trackedRepoId,
                caller.isPm() ? author : null,
                !caller.isPm() ? caller.githubId() : null,
                !caller.isPm(),
                normalizedType,
                range,
                keyset,
                resolvedLimit
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public DeveloperProfileResponse getDeveloperProfile(
            UUID workspaceId,
            long githubId,
            UUID repoId,
            Instant from,
            Instant to,
            String cursor,
            Integer limit
    ) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        if (!caller.isPm() && (caller.githubId() == null || !caller.githubId().equals(githubId))) {
            throw new ResourceNotFoundException("Developer not found");
        }

        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        DateRange range = querySupport.resolveDateRange(from, to);
        int resolvedLimit = querySupport.resolveLimit(limit);
        KeysetCursor keyset = querySupport.decodeCursor(cursor);

        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());

        // Check whether this contributor has ANY data in tracked repos of this workspace (across all time)
        String repoFilter = trackedRepoId != null ? " AND repo_id = ? " : "";
        String repoFilterReview = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        List<Object> existsParams = new ArrayList<>();
        existsParams.add(workspaceId);
        existsParams.add(githubId);
        if (trackedRepoId != null) {
            existsParams.add(trackedRepoId);
        }
        existsParams.add(workspaceId);
        existsParams.add(githubId);
        if (trackedRepoId != null) {
            existsParams.add(trackedRepoId);
        }
        existsParams.add(workspaceId);
        existsParams.add(githubId);
        if (trackedRepoId != null) {
            existsParams.add(trackedRepoId);
        }

        List<String> foundLogins = jdbcTemplate.query("""
                SELECT login FROM (
                    SELECT p.author_login AS login FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true AND p.author_github_id = ?
                      AND p.author_login NOT LIKE '%[bot]'
                """ + repoFilter + """
                    UNION ALL
                    SELECT COALESCE(c.author_login, c.author_name) AS login FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true AND c.author_github_id = ?
                      AND COALESCE(c.author_login, '') NOT LIKE '%[bot]'
                """ + repoFilter + """
                    UNION ALL
                    SELECT rv.reviewer_login AS login FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true AND rv.reviewer_github_id = ?
                      AND rv.reviewer_login NOT LIKE '%[bot]'
                """ + repoFilterReview + """
                ) sub
                LIMIT 1
                """,
                (rs, rowNum) -> rs.getString("login"),
                existsParams.toArray()
        );
        if (foundLogins.isEmpty()) {
            throw new ResourceNotFoundException("Developer not found");
        }
        String fallbackLogin = foundLogins.get(0);

        List<Object> headerParams = new ArrayList<>();
        // PR counts
        headerParams.add(fromTs);
        headerParams.add(toTs);
        headerParams.add(fromTs);
        headerParams.add(toTs);
        for (int i = 0; i < 4; i++) {
            headerParams.add(fromTs);
            headerParams.add(toTs);
        }
        headerParams.add(workspaceId);
        headerParams.add(githubId);
        if (trackedRepoId != null) {
            headerParams.add(trackedRepoId);
        }
        // Commit counts
        headerParams.add(workspaceId);
        headerParams.add(githubId);
        headerParams.add(fromTs);
        headerParams.add(toTs);
        if (trackedRepoId != null) {
            headerParams.add(trackedRepoId);
        }
        // Review counts
        headerParams.add(workspaceId);
        headerParams.add(githubId);
        headerParams.add(fromTs);
        headerParams.add(toTs);
        if (trackedRepoId != null) {
            headerParams.add(trackedRepoId);
        }
        // Member join
        headerParams.add(githubId);
        headerParams.add(workspaceId);

        String prRepoCond = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        String cRepoCond = trackedRepoId != null ? " AND c.repo_id = ? " : "";

        DeveloperProfileHeader header = jdbcTemplate.queryForObject("""
                WITH pr_stats AS (
                    SELECT COUNT(*) FILTER (WHERE p.created_at_gh BETWEEN ? AND ?) AS prs_opened,
                           COUNT(*) FILTER (WHERE p.merged_at BETWEEN ? AND ?) AS prs_merged,
                           COUNT(*) FILTER (WHERE p.state = 'open') AS open_prs,
                           MAX(GREATEST(
                               CASE WHEN p.created_at_gh BETWEEN ? AND ? THEN p.created_at_gh END,
                               CASE WHEN p.updated_at_gh BETWEEN ? AND ? THEN p.updated_at_gh END,
                               CASE WHEN p.merged_at BETWEEN ? AND ? THEN p.merged_at END,
                               CASE WHEN p.closed_at BETWEEN ? AND ? THEN p.closed_at END
                           )) AS last_pr_at
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true AND p.author_github_id = ?
                """ + prRepoCond + """
                ),
                commit_stats AS (
                    SELECT COUNT(*) AS commits, MAX(c.committed_at) AS last_commit_at
                    FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true AND c.author_github_id = ?
                      AND c.committed_at BETWEEN ? AND ?
                """ + cRepoCond + """
                ),
                review_stats AS (
                    SELECT COUNT(*) AS reviews_given, MAX(rv.submitted_at) AS last_review_at
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true AND rv.reviewer_github_id = ?
                      AND rv.submitted_at BETWEEN ? AND ?
                """ + prRepoCond + """
                )
                SELECT COALESCE(m.display_name, ?) AS display_name,
                       m.avatar_url,
                       (wm.member_id IS NOT NULL) AS member_linked,
                       wm.role AS workspace_role,
                       COALESCE(ps.prs_opened, 0) AS prs_opened,
                       COALESCE(ps.prs_merged, 0) AS prs_merged,
                       COALESCE(rs.reviews_given, 0) AS reviews_given,
                       COALESCE(cs.commits, 0) AS commits,
                       COALESCE(ps.open_prs, 0) AS open_prs,
                       GREATEST(ps.last_pr_at, cs.last_commit_at, rs.last_review_at) AS last_activity_at
                FROM pr_stats ps
                CROSS JOIN commit_stats cs
                CROSS JOIN review_stats rs
                LEFT JOIN member_identity mi
                    ON mi.provider = 'github' AND mi.external_id = CAST(? AS TEXT)
                LEFT JOIN workspace_member wm
                    ON wm.workspace_id = ? AND wm.member_id = mi.member_id
                LEFT JOIN member m
                    ON m.id = wm.member_id
                """,
                (rs, rowNum) -> {
                    Map<Long, List<RepoRef>> reposMap = teamReadService.fetchActiveReposBatch(
                            workspaceId, trackedRepoId, fromTs, toTs, List.of(githubId)
                    );
                    return new DeveloperProfileHeader(
                            githubId,
                            fallbackLogin,
                            rs.getString("display_name"),
                            rs.getString("avatar_url"),
                            rs.getBoolean("member_linked"),
                            rs.getString("workspace_role"),
                            reposMap.getOrDefault(githubId, List.of()),
                            rs.getTimestamp("last_activity_at") != null
                                    ? rs.getTimestamp("last_activity_at").toInstant()
                                    : null,
                            new ContributorCounts(
                                    rs.getInt("prs_opened"),
                                    rs.getInt("prs_merged"),
                                    rs.getInt("reviews_given"),
                                    rs.getInt("commits"),
                                    rs.getInt("open_prs")
                            )
                    );
                },
                mergeHeaderParams(fallbackLogin, headerParams)
        );

        CursorPage<ActivityItem> timeline = queryActivityFeed(
                workspaceId, trackedRepoId, null, githubId, true, null, range, keyset, resolvedLimit
        );
        CursorPage<PullRequestItem> pullRequests = prReadService.listPullRequestsForAuthor(
                workspaceId, trackedRepoId, githubId, range, null, resolvedLimit
        );
        CursorPage<DeveloperReviewItem> reviews = queryDeveloperReviews(
                workspaceId, trackedRepoId, githubId, fromTs, toTs, resolvedLimit
        );

        return new DeveloperProfileResponse(header, timeline, pullRequests, reviews);
    }

    private static Object[] mergeHeaderParams(String fallbackLogin, List<Object> headerParams) {
        // fallbackLogin goes into COALESCE(m.display_name, ?) which appears after review_stats and before mi.external_id
        List<Object> all = new ArrayList<>(headerParams.size() + 1);
        int insertAt = headerParams.size() - 2;
        all.addAll(headerParams.subList(0, insertAt));
        all.add(fallbackLogin);
        all.addAll(headerParams.subList(insertAt, headerParams.size()));
        return all.toArray();
    }

    private CursorPage<DeveloperReviewItem> queryDeveloperReviews(
            UUID workspaceId,
            UUID trackedRepoId,
            long githubId,
            Timestamp fromTs,
            Timestamp toTs,
            int limit
    ) {
        StringBuilder sql = new StringBuilder("""
                SELECT rv.id, r.id AS repo_id, r.full_name, p.id AS pr_id, p.number, p.title, rv.state, rv.submitted_at
                FROM pr_review rv
                JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE rv.workspace_id = ? AND r.tracked = true
                  AND rv.reviewer_github_id = ?
                  AND rv.submitted_at BETWEEN ? AND ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(workspaceId);
        params.add(githubId);
        params.add(fromTs);
        params.add(toTs);
        if (trackedRepoId != null) {
            sql.append(" AND p.repo_id = ?");
            params.add(trackedRepoId);
        }
        sql.append(" ORDER BY rv.submitted_at DESC, rv.id DESC LIMIT ?");
        params.add(limit + 1);

        List<DeveloperReviewItem> rows = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> new DeveloperReviewItem(
                        rs.getObject("id", UUID.class),
                        new RepoRef(rs.getObject("repo_id", UUID.class), rs.getString("full_name")),
                        new PrRef(rs.getObject("pr_id", UUID.class), rs.getInt("number")),
                        rs.getString("title"),
                        rs.getString("state"),
                        rs.getTimestamp("submitted_at").toInstant()
                ),
                params.toArray()
        );
        boolean hasMore = rows.size() > limit;
        List<DeveloperReviewItem> page = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore
                ? querySupport.encodeCursor(page.get(page.size() - 1).submittedAt(), page.get(page.size() - 1).id())
                : null;
        return new CursorPage<>(page, nextCursor);
    }

    private CursorPage<ActivityItem> queryActivityFeed(
            UUID workspaceId,
            UUID trackedRepoId,
            String authorParam,
            Long enforcedActorGithubId,
            boolean enforceActorId,
            String normalizedType,
            DateRange range,
            KeysetCursor keyset,
            int limit
    ) {
        if (enforceActorId && enforcedActorGithubId == null) {
            return new CursorPage<>(List.of(), null);
        }

        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());
        List<String> branches = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (normalizedType == null || "commit".equals(normalizedType)) {
            StringBuilder b = new StringBuilder("""
                    SELECT 'commit' AS type,
                           c.committed_at AS occurred_at,
                           c.id AS item_id,
                           r.id AS repo_id,
                           r.full_name,
                           c.author_github_id AS actor_github_id,
                           COALESCE(c.author_login, c.author_name) AS actor_login,
                           c.message_subject AS title,
                           p.id AS pr_id,
                           p.number AS pr_number,
                           c.sha AS ref_sha
                    FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    LEFT JOIN pull_request p ON p.id = c.pull_request_id AND p.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true
                      AND COALESCE(c.author_login, '') NOT LIKE '%[bot]'
                      AND c.committed_at BETWEEN ? AND ?
                    """);
            params.add(workspaceId);
            params.add(fromTs);
            params.add(toTs);
            if (trackedRepoId != null) {
                b.append(" AND c.repo_id = ?");
                params.add(trackedRepoId);
            }
            if (enforceActorId) {
                b.append(" AND c.author_github_id = ?");
                params.add(enforcedActorGithubId);
            } else if (authorParam != null && !authorParam.isBlank()) {
                appendAuthorFilter(b, params, authorParam, "c.author_github_id", "c.author_login");
            }
            branches.add(b.toString());
        }

        if (normalizedType == null || "pr_opened".equals(normalizedType)) {
            branches.add(buildPrActivityBranch(
                    "pr_opened", "p.created_at_gh", null,
                    workspaceId, trackedRepoId, authorParam, enforcedActorGithubId, enforceActorId, fromTs, toTs, params
            ));
        }

        if (normalizedType == null || "pr_merged".equals(normalizedType)) {
            branches.add(buildPrActivityBranch(
                    "pr_merged", "p.merged_at", "p.merged_at IS NOT NULL",
                    workspaceId, trackedRepoId, authorParam, enforcedActorGithubId, enforceActorId, fromTs, toTs, params
            ));
        }

        if (normalizedType == null || "pr_closed".equals(normalizedType)) {
            branches.add(buildPrActivityBranch(
                    "pr_closed", "p.closed_at", "p.closed_at IS NOT NULL AND p.merged_at IS NULL",
                    workspaceId, trackedRepoId, authorParam, enforcedActorGithubId, enforceActorId, fromTs, toTs, params
            ));
        }

        if (normalizedType == null || "review".equals(normalizedType)) {
            StringBuilder b = new StringBuilder("""
                    SELECT 'review' AS type,
                           rv.submitted_at AS occurred_at,
                           rv.id AS item_id,
                           r.id AS repo_id,
                           r.full_name,
                           rv.reviewer_github_id AS actor_github_id,
                           rv.reviewer_login AS actor_login,
                           rv.state || ': ' || p.title AS title,
                           p.id AS pr_id,
                           p.number AS pr_number,
                           CAST(NULL AS TEXT) AS ref_sha
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true
                      AND rv.reviewer_login NOT LIKE '%[bot]'
                      AND rv.submitted_at BETWEEN ? AND ?
                    """);
            params.add(workspaceId);
            params.add(fromTs);
            params.add(toTs);
            if (trackedRepoId != null) {
                b.append(" AND p.repo_id = ?");
                params.add(trackedRepoId);
            }
            if (enforceActorId) {
                b.append(" AND rv.reviewer_github_id = ?");
                params.add(enforcedActorGithubId);
            } else if (authorParam != null && !authorParam.isBlank()) {
                appendAuthorFilter(b, params, authorParam, "rv.reviewer_github_id", "rv.reviewer_login");
            }
            branches.add(b.toString());
        }

        StringBuilder outer = new StringBuilder("SELECT * FROM (\n");
        outer.append(String.join("\nUNION ALL\n", branches));
        outer.append("\n) feed");
        if (keyset != null) {
            Timestamp cursorTs = Timestamp.from(keyset.timestamp());
            outer.append(" WHERE (feed.occurred_at < ? OR (feed.occurred_at = ? AND feed.item_id < ?))");
            params.add(cursorTs);
            params.add(cursorTs);
            params.add(keyset.id());
        }
        outer.append(" ORDER BY feed.occurred_at DESC, feed.item_id DESC LIMIT ?");
        params.add(limit + 1);

        List<ActivityRow> fetched = jdbcTemplate.query(
                outer.toString(),
                (rs, rowNum) -> {
                    long actorGhId = rs.getLong("actor_github_id");
                    Long nullableActorId = rs.wasNull() ? null : actorGhId;
                    UUID prId = rs.getObject("pr_id", UUID.class);
                    Integer prNumber = prId != null ? rs.getInt("pr_number") : null;
                    return new ActivityRow(
                            rs.getObject("item_id", UUID.class),
                            new ActivityItem(
                                    rs.getString("type"),
                                    rs.getTimestamp("occurred_at").toInstant(),
                                    new RepoRef(rs.getObject("repo_id", UUID.class), rs.getString("full_name")),
                                    new ActorRef(nullableActorId, rs.getString("actor_login")),
                                    rs.getString("title"),
                                    prId != null ? new PrRef(prId, prNumber) : null,
                                    rs.getString("ref_sha")
                            )
                    );
                },
                params.toArray()
        );

        boolean hasMore = fetched.size() > limit;
        List<ActivityRow> page = hasMore ? fetched.subList(0, limit) : fetched;
        List<ActivityItem> items = page.stream().map(ActivityRow::item).toList();
        String nextCursor = null;
        if (hasMore) {
            ActivityRow last = page.get(page.size() - 1);
            nextCursor = querySupport.encodeCursor(last.item().occurredAt(), last.itemId());
        }
        return new CursorPage<>(items, nextCursor);
    }

    private static String buildPrActivityBranch(
            String typeLabel,
            String tsColumn,
            String extraPredicate,
            UUID workspaceId,
            UUID trackedRepoId,
            String authorParam,
            Long enforcedActorGithubId,
            boolean enforceActorId,
            Timestamp fromTs,
            Timestamp toTs,
            List<Object> params
    ) {
        StringBuilder b = new StringBuilder();
        b.append("SELECT '").append(typeLabel).append("' AS type, ")
                .append(tsColumn).append(" AS occurred_at, ")
                .append("""
                        p.id AS item_id,
                        r.id AS repo_id,
                        r.full_name,
                        p.author_github_id AS actor_github_id,
                        p.author_login AS actor_login,
                        p.title AS title,
                        p.id AS pr_id,
                        p.number AS pr_number,
                        p.head_sha AS ref_sha
                        FROM pull_request p
                        JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                        WHERE p.workspace_id = ? AND r.tracked = true
                          AND p.author_login NOT LIKE '%[bot]'
                        """);
        params.add(workspaceId);
        if (extraPredicate != null) {
            b.append(" AND ").append(extraPredicate);
        }
        b.append(" AND ").append(tsColumn).append(" BETWEEN ? AND ?");
        params.add(fromTs);
        params.add(toTs);
        if (trackedRepoId != null) {
            b.append(" AND p.repo_id = ?");
            params.add(trackedRepoId);
        }
        if (enforceActorId) {
            b.append(" AND p.author_github_id = ?");
            params.add(enforcedActorGithubId);
        } else if (authorParam != null && !authorParam.isBlank()) {
            appendAuthorFilter(b, params, authorParam, "p.author_github_id", "p.author_login");
        }
        return b.toString();
    }

    private static void appendAuthorFilter(
            StringBuilder sql,
            List<Object> params,
            String authorParam,
            String idCol,
            String loginCol
    ) {
        String trimmed = authorParam.trim();
        try {
            long id = Long.parseLong(trimmed);
            sql.append(" AND ").append(idCol).append(" = ?");
            params.add(id);
        } catch (NumberFormatException ex) {
            sql.append(" AND LOWER(").append(loginCol).append(") = LOWER(?)");
            params.add(trimmed);
        }
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        String lower = type.trim().toLowerCase();
        if (!VALID_ACTIVITY_TYPES.contains(lower)) {
            throw new IllegalArgumentException("Invalid activity type: " + type);
        }
        return lower;
    }

    private record ActivityRow(UUID itemId, ActivityItem item) {
    }
}
