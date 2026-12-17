package com.rollcall.report;

import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.report.ReadApiDtos.ActorRef;
import com.rollcall.report.ReadApiDtos.AuthorRef;
import com.rollcall.report.ReadApiDtos.CursorPage;
import com.rollcall.report.ReadApiDtos.PrCheckRunDetail;
import com.rollcall.report.ReadApiDtos.PrCommitDetail;
import com.rollcall.report.ReadApiDtos.PrReviewDetail;
import com.rollcall.report.ReadApiDtos.PullRequestDetail;
import com.rollcall.report.ReadApiDtos.PullRequestItem;
import com.rollcall.report.ReadApiDtos.RepoRef;
import com.rollcall.report.ReadApiDtos.ReviewSummary;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import com.rollcall.report.ReadApiQuerySupport.DateRange;
import com.rollcall.report.ReadApiQuerySupport.KeysetCursor;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PullRequestReadService {

    private static final Set<String> VALID_STATES = Set.of("open", "merged", "closed", "draft");
    private static final Set<String> FAILING_CONCLUSIONS = Set.of(
            "failure", "timed_out", "cancelled", "action_required", "startup_failure"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final Clock clock;

    public PullRequestReadService(JdbcTemplate jdbcTemplate, ReadApiQuerySupport querySupport, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public CursorPage<PullRequestItem> listPullRequests(
            UUID workspaceId,
            UUID repoId,
            String state,
            String author,
            String q,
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

        String normalizedState = normalizeState(state);
        String trimmedQ = validateSearchQuery(q);

        if (!caller.isPm() && author != null && !author.isBlank() && !caller.matchesAuthorParam(author)) {
            throw new ResourceNotFoundException("Pull requests not found");
        }

        return queryPullRequestsPage(
                workspaceId,
                trackedRepoId,
                normalizedState,
                caller.isPm() ? author : null,
                !caller.isPm() ? caller.githubId() : null,
                !caller.isPm(),
                trimmedQ,
                range,
                keyset,
                resolvedLimit
        );
    }

    @Transactional(readOnly = true)
    public CursorPage<PullRequestItem> listPullRequestsForAuthor(
            UUID workspaceId,
            UUID trackedRepoId,
            long authorGithubId,
            DateRange range,
            KeysetCursor keyset,
            int limit
    ) {
        return queryPullRequestsPage(
                workspaceId,
                trackedRepoId,
                null,
                null,
                authorGithubId,
                true,
                null,
                range,
                keyset,
                limit
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public PullRequestDetail getPullRequestDetail(UUID workspaceId, UUID prId) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);

        List<PrRow> rows = jdbcTemplate.query("""
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title, p.state, p.draft,
                       p.author_github_id, p.author_login,
                       (wm.member_id IS NOT NULL) AS member_linked,
                       p.head_ref, p.base_ref, p.head_sha,
                       p.additions, p.deletions, p.changed_files,
                       p.created_at_gh, p.updated_at_gh, p.merged_at, p.closed_at
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                LEFT JOIN member_identity mi
                    ON mi.provider = 'github' AND mi.external_id = CAST(p.author_github_id AS TEXT)
                LEFT JOIN workspace_member wm
                    ON wm.workspace_id = p.workspace_id AND wm.member_id = mi.member_id
                WHERE p.workspace_id = ? AND p.id = ? AND r.tracked = true
                """,
                (rs, rowNum) -> mapPrRow(rs),
                workspaceId, prId
        );

        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Pull request not found");
        }
        PrRow pr = rows.get(0);
        if (!caller.isPm() && (caller.githubId() == null || !caller.githubId().equals(pr.authorGithubId()))) {
            throw new ResourceNotFoundException("Pull request not found");
        }

        List<PrReviewDetail> reviews = jdbcTemplate.query("""
                SELECT reviewer_github_id, reviewer_login, state, submitted_at
                FROM pr_review
                WHERE workspace_id = ? AND pull_request_id = ?
                ORDER BY submitted_at ASC, id ASC
                """,
                (rs, rowNum) -> new PrReviewDetail(
                        new ActorRef(getNullableLong(rs, "reviewer_github_id"), rs.getString("reviewer_login")),
                        rs.getString("state"),
                        rs.getTimestamp("submitted_at").toInstant()
                ),
                workspaceId, prId
        );

        List<PrCommitDetail> commits = jdbcTemplate.query("""
                SELECT sha, message_subject, author_github_id, author_login, author_name, committed_at
                FROM commit
                WHERE workspace_id = ? AND pull_request_id = ?
                ORDER BY committed_at DESC, id DESC
                """,
                (rs, rowNum) -> {
                    String sha = rs.getString("sha");
                    String shortSha = sha.length() > 7 ? sha.substring(0, 7) : sha;
                    String login = rs.getString("author_login");
                    return new PrCommitDetail(
                            shortSha,
                            sha,
                            rs.getString("message_subject"),
                            new ActorRef(
                                    getNullableLong(rs, "author_github_id"),
                                    login != null ? login : rs.getString("author_name")
                            ),
                            rs.getTimestamp("committed_at").toInstant()
                    );
                },
                workspaceId, prId
        );

        List<PrCheckRunDetail> checkRuns = jdbcTemplate.query("""
                SELECT DISTINCT ON (name) name, status, conclusion
                FROM check_run
                WHERE workspace_id = ? AND repo_id = ? AND head_sha = ?
                ORDER BY name ASC, updated_at DESC, id DESC
                """,
                (rs, rowNum) -> new PrCheckRunDetail(
                        rs.getString("name"),
                        rs.getString("status"),
                        rs.getString("conclusion")
                ),
                workspaceId, pr.repoId(), pr.headSha()
        );

        ReviewSummary reviewSummary = aggregateReviewDetails(reviews);
        String ciStatus = computeCiStatus(checkRuns);
        return new PullRequestDetail(
                pr.id(),
                new RepoRef(pr.repoId(), pr.repoFullName()),
                pr.number(),
                pr.title(),
                pr.state(),
                pr.draft(),
                new AuthorRef(pr.authorGithubId(), pr.authorLogin(), pr.memberLinked()),
                pr.headRef(),
                pr.baseRef(),
                pr.additions(),
                pr.deletions(),
                pr.changedFiles(),
                pr.createdAt(),
                pr.updatedAt(),
                pr.mergedAt(),
                pr.closedAt(),
                computeAgeDays(pr, clock.instant()),
                ciStatus,
                reviewSummary,
                reviews,
                commits,
                checkRuns
        );
    }

    private CursorPage<PullRequestItem> queryPullRequestsPage(
            UUID workspaceId,
            UUID trackedRepoId,
            String normalizedState,
            String authorParam,
            Long enforcedAuthorGithubId,
            boolean enforceAuthorId,
            String trimmedQ,
            DateRange range,
            KeysetCursor keyset,
            int limit
    ) {
        if (enforceAuthorId && enforcedAuthorGithubId == null) {
            return new CursorPage<>(List.of(), null);
        }

        StringBuilder sql = new StringBuilder("""
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title, p.state, p.draft,
                       p.author_github_id, p.author_login,
                       (wm.member_id IS NOT NULL) AS member_linked,
                       p.head_ref, p.base_ref, p.head_sha,
                       p.additions, p.deletions, p.changed_files,
                       p.created_at_gh, p.updated_at_gh, p.merged_at, p.closed_at
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                LEFT JOIN member_identity mi
                    ON mi.provider = 'github' AND mi.external_id = CAST(p.author_github_id AS TEXT)
                LEFT JOIN workspace_member wm
                    ON wm.workspace_id = p.workspace_id AND wm.member_id = mi.member_id
                WHERE p.workspace_id = ?
                  AND r.tracked = true
                """);
        List<Object> params = new ArrayList<>();
        params.add(workspaceId);

        if (trackedRepoId != null) {
            sql.append(" AND p.repo_id = ?");
            params.add(trackedRepoId);
        }

        if (normalizedState != null) {
            if ("draft".equals(normalizedState)) {
                sql.append(" AND p.state = 'open' AND p.draft = true");
            } else {
                sql.append(" AND p.state = ?");
                params.add(normalizedState);
            }
        }

        if (enforceAuthorId) {
            sql.append(" AND p.author_github_id = ?");
            params.add(enforcedAuthorGithubId);
        } else if (authorParam != null && !authorParam.isBlank()) {
            String trimmedAuthor = authorParam.trim();
            Long parsedId = tryParseLong(trimmedAuthor);
            if (parsedId != null) {
                sql.append(" AND p.author_github_id = ?");
                params.add(parsedId);
            } else {
                sql.append(" AND LOWER(p.author_login) = LOWER(?)");
                params.add(trimmedAuthor);
            }
        }

        if (trimmedQ != null) {
            String likePattern = "%" + ReadApiQuerySupport.escapeLike(trimmedQ) + "%";
            Integer parsedNum = tryParsePrNumber(trimmedQ);
            if (parsedNum != null) {
                sql.append("""
                         AND (p.title ILIKE ? ESCAPE '\\'
                              OR p.head_ref ILIKE ? ESCAPE '\\'
                              OR p.author_login ILIKE ? ESCAPE '\\'
                              OR p.number = ?)
                        """);
                params.add(likePattern);
                params.add(likePattern);
                params.add(likePattern);
                params.add(parsedNum);
            } else {
                sql.append("""
                         AND (p.title ILIKE ? ESCAPE '\\'
                              OR p.head_ref ILIKE ? ESCAPE '\\'
                              OR p.author_login ILIKE ? ESCAPE '\\')
                        """);
                params.add(likePattern);
                params.add(likePattern);
                params.add(likePattern);
            }
        }

        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());
        sql.append("""
                 AND (
                     (p.created_at_gh >= ? AND p.created_at_gh <= ?)
                     OR (p.updated_at_gh >= ? AND p.updated_at_gh <= ?)
                     OR (p.merged_at >= ? AND p.merged_at <= ?)
                     OR (p.closed_at >= ? AND p.closed_at <= ?)
                     OR EXISTS (
                         SELECT 1 FROM pr_review rv
                         WHERE rv.workspace_id = p.workspace_id
                           AND rv.pull_request_id = p.id
                           AND rv.submitted_at >= ? AND rv.submitted_at <= ?
                     )
                 )
                """);
        for (int i = 0; i < 5; i++) {
            params.add(fromTs);
            params.add(toTs);
        }

        if (keyset != null) {
            Timestamp cursorTs = Timestamp.from(keyset.timestamp());
            sql.append(" AND (p.updated_at_gh < ? OR (p.updated_at_gh = ? AND p.id < ?))");
            params.add(cursorTs);
            params.add(cursorTs);
            params.add(keyset.id());
        }

        sql.append(" ORDER BY p.updated_at_gh DESC, p.id DESC LIMIT ?");
        params.add(limit + 1);

        List<PrRow> fetched = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> mapPrRow(rs),
                params.toArray()
        );

        boolean hasMore = fetched.size() > limit;
        List<PrRow> pageRows = hasMore ? fetched.subList(0, limit) : fetched;
        if (pageRows.isEmpty()) {
            return new CursorPage<>(List.of(), null);
        }

        Map<UUID, ReviewSummary> reviewsByPr = fetchReviewSummariesBatch(workspaceId, pageRows);
        Map<String, String> ciByHeadSha = fetchCiStatusBatch(workspaceId, pageRows);

        List<PullRequestItem> items = new ArrayList<>(pageRows.size());
        for (PrRow pr : pageRows) {
            ReviewSummary rs = reviewsByPr.getOrDefault(
                    pr.id(), new ReviewSummary(0, 0, 0, List.of())
            );
            String ci = pr.headSha().isBlank()
                    ? "NONE"
                    : ciByHeadSha.getOrDefault(pr.repoId() + "|" + pr.headSha(), "NONE");
            items.add(new PullRequestItem(
                    pr.id(),
                    new RepoRef(pr.repoId(), pr.repoFullName()),
                    pr.number(),
                    pr.title(),
                    pr.state(),
                    pr.draft(),
                    new AuthorRef(pr.authorGithubId(), pr.authorLogin(), pr.memberLinked()),
                    pr.headRef(),
                    pr.baseRef(),
                    pr.additions(),
                    pr.deletions(),
                    pr.changedFiles(),
                    pr.createdAt(),
                    pr.updatedAt(),
                    pr.mergedAt(),
                    pr.closedAt(),
                    computeAgeDays(pr, clock.instant()),
                    ci,
                    rs
            ));
        }

        String nextCursor = null;
        if (hasMore) {
            PrRow last = pageRows.get(pageRows.size() - 1);
            nextCursor = querySupport.encodeCursor(last.updatedAt(), last.id());
        }
        return new CursorPage<>(items, nextCursor);
    }

    private Map<UUID, ReviewSummary> fetchReviewSummariesBatch(UUID workspaceId, List<PrRow> prs) {
        UUID[] prIds = prs.stream().map(PrRow::id).toArray(UUID[]::new);
        Map<UUID, ReviewAgg> aggs = new HashMap<>();
        jdbcTemplate.query(
                (Connection con) -> {
                    var ps = con.prepareStatement("""
                            SELECT pull_request_id, state, reviewer_login
                            FROM pr_review
                            WHERE workspace_id = ? AND pull_request_id = ANY(?)
                            ORDER BY submitted_at ASC, id ASC
                            """);
                    ps.setObject(1, workspaceId);
                    Array arr = con.createArrayOf("uuid", prIds);
                    ps.setArray(2, arr);
                    return ps;
                },
                rs -> {
                    UUID prId = rs.getObject("pull_request_id", UUID.class);
                    String state = rs.getString("state");
                    String login = rs.getString("reviewer_login");
                    ReviewAgg agg = aggs.computeIfAbsent(prId, ignored -> new ReviewAgg());
                    if ("APPROVED".equals(state)) {
                        agg.approvals++;
                    } else if ("CHANGES_REQUESTED".equals(state)) {
                        agg.changesRequested++;
                    } else if ("COMMENTED".equals(state)) {
                        agg.comments++;
                    }
                    if (login != null && !login.isBlank()) {
                        agg.reviewers.add(login);
                    }
                }
        );

        Map<UUID, ReviewSummary> result = new HashMap<>();
        for (var entry : aggs.entrySet()) {
            ReviewAgg a = entry.getValue();
            result.put(entry.getKey(), new ReviewSummary(
                    a.approvals, a.changesRequested, a.comments, List.copyOf(a.reviewers)
            ));
        }
        return result;
    }

    private Map<String, String> fetchCiStatusBatch(UUID workspaceId, List<PrRow> prs) {
        String[] shas = prs.stream()
                .map(PrRow::headSha)
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .toArray(String[]::new);
        if (shas.length == 0) {
            return Map.of();
        }

        Map<String, List<PrCheckRunDetail>> runsByKey = new HashMap<>();
        jdbcTemplate.query(
                (Connection con) -> {
                    var ps = con.prepareStatement("""
                            SELECT DISTINCT ON (repo_id, head_sha, name)
                                   repo_id, head_sha, name, status, conclusion
                            FROM check_run
                            WHERE workspace_id = ? AND head_sha = ANY(?)
                            ORDER BY repo_id, head_sha, name, updated_at DESC, id DESC
                            """);
                    ps.setObject(1, workspaceId);
                    Array arr = con.createArrayOf("text", shas);
                    ps.setArray(2, arr);
                    return ps;
                },
                rs -> {
                    String key = rs.getObject("repo_id", UUID.class) + "|" + rs.getString("head_sha");
                    runsByKey.computeIfAbsent(key, ignored -> new ArrayList<>())
                            .add(new PrCheckRunDetail(
                                    rs.getString("name"),
                                    rs.getString("status"),
                                    rs.getString("conclusion")
                            ));
                }
        );

        Map<String, String> result = new HashMap<>();
        for (var entry : runsByKey.entrySet()) {
            result.put(entry.getKey(), computeCiStatus(entry.getValue()));
        }
        return result;
    }

    private static ReviewSummary aggregateReviewDetails(List<PrReviewDetail> reviews) {
        int approvals = 0;
        int changesRequested = 0;
        int comments = 0;
        Set<String> reviewers = new LinkedHashSet<>();
        for (PrReviewDetail r : reviews) {
            if ("APPROVED".equals(r.state())) {
                approvals++;
            } else if ("CHANGES_REQUESTED".equals(r.state())) {
                changesRequested++;
            } else if ("COMMENTED".equals(r.state())) {
                comments++;
            }
            if (r.reviewer() != null && r.reviewer().login() != null) {
                reviewers.add(r.reviewer().login());
            }
        }
        return new ReviewSummary(approvals, changesRequested, comments, List.copyOf(reviewers));
    }

    private static String computeCiStatus(List<PrCheckRunDetail> runs) {
        if (runs == null || runs.isEmpty()) {
            return "NONE";
        }
        boolean hasPending = false;
        for (PrCheckRunDetail cr : runs) {
            String conclusion = cr.conclusion() != null ? cr.conclusion().toLowerCase() : "";
            if (FAILING_CONCLUSIONS.contains(conclusion)) {
                return "FAILING";
            }
            if (!"completed".equalsIgnoreCase(cr.status())) {
                hasPending = true;
            }
        }
        return hasPending ? "PENDING" : "PASSING";
    }

    private static long computeAgeDays(PrRow pr, Instant now) {
        Instant end = pr.mergedAt() != null
                ? pr.mergedAt()
                : (pr.closedAt() != null ? pr.closedAt() : now);
        long days = ChronoUnit.DAYS.between(pr.createdAt(), end);
        return Math.max(0, days);
    }

    private static PrRow mapPrRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new PrRow(
                rs.getObject("id", UUID.class),
                rs.getObject("repo_id", UUID.class),
                rs.getString("full_name"),
                rs.getInt("number"),
                rs.getString("title"),
                rs.getString("state"),
                rs.getBoolean("draft"),
                getNullableLong(rs, "author_github_id"),
                rs.getString("author_login"),
                rs.getBoolean("member_linked"),
                rs.getString("head_ref"),
                rs.getString("base_ref"),
                rs.getString("head_sha"),
                rs.getInt("additions"),
                rs.getInt("deletions"),
                rs.getInt("changed_files"),
                rs.getTimestamp("created_at_gh").toInstant(),
                rs.getTimestamp("updated_at_gh").toInstant(),
                rs.getTimestamp("merged_at") != null ? rs.getTimestamp("merged_at").toInstant() : null,
                rs.getTimestamp("closed_at") != null ? rs.getTimestamp("closed_at").toInstant() : null
        );
    }

    private static Long getNullableLong(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    private static String normalizeState(String state) {
        if (state == null || state.isBlank()) {
            return null;
        }
        String lower = state.trim().toLowerCase();
        if (!VALID_STATES.contains(lower)) {
            throw new IllegalArgumentException("Invalid state filter: " + state);
        }
        return lower;
    }

    private static String validateSearchQuery(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("Search query q must be at most 100 characters");
        }
        return trimmed;
    }

    private static Long tryParseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer tryParsePrNumber(String q) {
        String candidate = q.startsWith("#") ? q.substring(1) : q;
        if (candidate.isEmpty()) {
            return null;
        }
        try {
            int n = Integer.parseInt(candidate);
            return n > 0 ? n : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static class ReviewAgg {
        int approvals;
        int changesRequested;
        int comments;
        final Set<String> reviewers = new LinkedHashSet<>();
    }

    private record PrRow(
            UUID id,
            UUID repoId,
            String repoFullName,
            int number,
            String title,
            String state,
            boolean draft,
            Long authorGithubId,
            String authorLogin,
            boolean memberLinked,
            String headRef,
            String baseRef,
            String headSha,
            int additions,
            int deletions,
            int changedFiles,
            Instant createdAt,
            Instant updatedAt,
            Instant mergedAt,
            Instant closedAt
    ) {
    }
}
