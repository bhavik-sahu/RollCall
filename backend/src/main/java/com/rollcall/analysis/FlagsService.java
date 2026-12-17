package com.rollcall.analysis;

import com.rollcall.analysis.FlagEvaluationContext.ContributorActivitySnapshot;
import com.rollcall.analysis.FlagEvaluationContext.LatestCheckRunSnapshot;
import com.rollcall.analysis.FlagEvaluationContext.LatestReviewSnapshot;
import com.rollcall.analysis.FlagEvaluationContext.OpenPrSnapshot;
import com.rollcall.analysis.FlagEvaluationContext.ReviewerCountSnapshot;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.WorkspaceSettingsResponse;
import com.rollcall.report.ReadApiDtos.CursorPage;
import com.rollcall.report.ReadApiDtos.RepoRef;
import com.rollcall.report.ReadApiQuerySupport;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FlagsService {

    private static final Comparator<FlagItem> FLAG_ORDER = Comparator
            .comparingInt((FlagItem f) -> FlagSeverity.valueOf(f.severity()).rank()).reversed()
            .thenComparing(FlagItem::since)
            .thenComparing(FlagItem::rule)
            .thenComparing(f -> f.subject().key());

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final WorkspaceSettingsService settingsService;
    private final FlagDismissalService dismissalService;
    private final List<FlagRule> rules;
    private final Clock clock;

    public FlagsService(
            JdbcTemplate jdbcTemplate,
            ReadApiQuerySupport querySupport,
            WorkspaceSettingsService settingsService,
            FlagDismissalService dismissalService,
            List<FlagRule> rules,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.settingsService = settingsService;
        this.dismissalService = dismissalService;
        this.rules = rules;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public CursorPage<FlagItem> listFlags(
            UUID workspaceId,
            UUID repoId,
            String rule,
            String severity,
            Boolean includeDismissed,
            String cursor,
            Integer limit
    ) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        FlagRuleType ruleFilter = parseRuleFilter(rule);
        FlagSeverity severityFilter = parseSeverityFilter(severity);
        boolean showDismissed = Boolean.TRUE.equals(includeDismissed);
        int resolvedLimit = querySupport.resolveLimit(limit);
        FlagCursor decodedCursor = decodeFlagCursor(cursor);

        List<FlagItem> evaluated = evaluateWorkspaceFlags(workspaceId, trackedRepoId, caller, showDismissed);

        List<FlagItem> filtered = new ArrayList<>();
        for (FlagItem item : evaluated) {
            if (ruleFilter != null && !item.rule().equals(ruleFilter.name())) {
                continue;
            }
            if (severityFilter != null && !item.severity().equals(severityFilter.name())) {
                continue;
            }
            if (decodedCursor != null && compareToCursor(item, decodedCursor) <= 0) {
                continue;
            }
            filtered.add(item);
        }

        boolean hasMore = filtered.size() > resolvedLimit;
        List<FlagItem> page = hasMore ? filtered.subList(0, resolvedLimit) : filtered;
        String nextCursor = hasMore ? encodeFlagCursor(page.get(page.size() - 1)) : null;
        return new CursorPage<>(page, nextCursor);
    }

    @Transactional(readOnly = true)
    public List<FlagItem> evaluateWorkspaceFlags(
            UUID workspaceId,
            UUID trackedRepoId,
            CallerContext caller,
            boolean includeDismissed
    ) {
        FlagEvaluationContext ctx = buildContext(workspaceId, trackedRepoId, caller);
        Set<String> dismissedKeys = dismissalService.loadDismissedKeys(workspaceId);

        List<FlagItem> result = new ArrayList<>();
        for (FlagRule rule : rules) {
            for (FlagItem item : rule.evaluate(ctx)) {
                boolean isDismissed = dismissedKeys.contains(
                        FlagDismissalService.dismissalKey(item.rule(), item.subject().key())
                );
                if (!includeDismissed && isDismissed) {
                    continue;
                }
                result.add(isDismissed
                        ? new FlagItem(
                                item.rule(), item.severity(), item.repo(), item.subject(),
                                item.since(), item.detail(), item.pr(), true)
                        : item);
            }
        }
        result.sort(FLAG_ORDER);
        return result;
    }

    private FlagEvaluationContext buildContext(UUID workspaceId, UUID trackedRepoId, CallerContext caller) {
        Instant now = clock.instant();
        WorkspaceSettingsResponse settings = settingsService.loadSettings(workspaceId);

        List<OpenPrSnapshot> openPrs = loadOpenNonDraftPrs(workspaceId, trackedRepoId, caller);
        Map<UUID, LatestReviewSnapshot> latestReviews = loadLatestReviewByPr(workspaceId, openPrs);
        Map<String, List<LatestCheckRunSnapshot>> latestChecks = loadLatestChecksByRepoSha(workspaceId, openPrs);

        List<ContributorActivitySnapshot> recentContributors = caller.isPm()
                ? loadRecentContributors(workspaceId, trackedRepoId, now)
                : List.of();
        List<ReviewerCountSnapshot> windowReviews = caller.isPm()
                ? loadWindowReviewCounts(workspaceId, trackedRepoId, now, settings.bottleneckWindowDays())
                : List.of();
        int totalWindowReviews = windowReviews.stream().mapToInt(ReviewerCountSnapshot::reviewCount).sum();

        return new FlagEvaluationContext(
                workspaceId,
                trackedRepoId,
                caller.isPm(),
                now,
                settings,
                openPrs,
                latestReviews,
                latestChecks,
                recentContributors,
                windowReviews,
                totalWindowReviews
        );
    }

    private List<OpenPrSnapshot> loadOpenNonDraftPrs(UUID workspaceId, UUID trackedRepoId, CallerContext caller) {
        if (!caller.isPm() && caller.githubId() == null) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder("""
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title,
                       p.author_github_id, p.author_login, p.head_sha,
                       p.additions, p.deletions, p.created_at_gh, p.updated_at_gh
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ?
                  AND r.tracked = true
                  AND p.state = 'open'
                  AND p.draft = false
                  AND p.author_login NOT LIKE '%[bot]'
                """);
        List<Object> params = new ArrayList<>();
        params.add(workspaceId);
        if (trackedRepoId != null) {
            sql.append(" AND p.repo_id = ?");
            params.add(trackedRepoId);
        }
        if (!caller.isPm()) {
            sql.append(" AND p.author_github_id = ?");
            params.add(caller.githubId());
        }
        sql.append(" ORDER BY p.updated_at_gh ASC, p.id ASC");

        return jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> {
                    long authId = rs.getLong("author_github_id");
                    Long nullableAuthId = rs.wasNull() ? null : authId;
                    return new OpenPrSnapshot(
                            rs.getObject("id", UUID.class),
                            new RepoRef(rs.getObject("repo_id", UUID.class), rs.getString("full_name")),
                            rs.getInt("number"),
                            rs.getString("title"),
                            nullableAuthId,
                            rs.getString("author_login"),
                            rs.getString("head_sha"),
                            rs.getInt("additions"),
                            rs.getInt("deletions"),
                            rs.getTimestamp("created_at_gh").toInstant(),
                            rs.getTimestamp("updated_at_gh").toInstant()
                    );
                },
                params.toArray()
        );
    }

    private Map<UUID, LatestReviewSnapshot> loadLatestReviewByPr(UUID workspaceId, List<OpenPrSnapshot> openPrs) {
        if (openPrs.isEmpty()) {
            return Map.of();
        }
        UUID[] prIds = openPrs.stream().map(OpenPrSnapshot::id).toArray(UUID[]::new);
        Map<UUID, LatestReviewSnapshot> map = new HashMap<>();
        jdbcTemplate.query(
                (Connection con) -> {
                    var ps = con.prepareStatement("""
                            SELECT DISTINCT ON (pull_request_id)
                                   pull_request_id, state, submitted_at
                            FROM pr_review
                            WHERE workspace_id = ? AND pull_request_id = ANY(?)
                            ORDER BY pull_request_id, submitted_at DESC, id DESC
                            """);
                    ps.setObject(1, workspaceId);
                    Array arr = con.createArrayOf("uuid", prIds);
                    ps.setArray(2, arr);
                    return ps;
                },
                rs -> {
                    map.put(
                            rs.getObject("pull_request_id", UUID.class),
                            new LatestReviewSnapshot(rs.getString("state"), rs.getTimestamp("submitted_at").toInstant())
                    );
                }
        );
        return map;
    }

    private Map<String, List<LatestCheckRunSnapshot>> loadLatestChecksByRepoSha(
            UUID workspaceId,
            List<OpenPrSnapshot> openPrs
    ) {
        String[] shas = openPrs.stream()
                .map(OpenPrSnapshot::headSha)
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .toArray(String[]::new);
        if (shas.length == 0) {
            return Map.of();
        }
        Map<String, List<LatestCheckRunSnapshot>> map = new HashMap<>();
        jdbcTemplate.query(
                (Connection con) -> {
                    var ps = con.prepareStatement("""
                            SELECT DISTINCT ON (repo_id, head_sha, name)
                                   repo_id, head_sha, name, status, conclusion, updated_at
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
                    map.computeIfAbsent(key, ignored -> new ArrayList<>())
                            .add(new LatestCheckRunSnapshot(
                                    rs.getString("name"),
                                    rs.getString("status"),
                                    rs.getString("conclusion"),
                                    rs.getTimestamp("updated_at").toInstant()
                            ));
                }
        );
        return map;
    }

    private List<ContributorActivitySnapshot> loadRecentContributors(UUID workspaceId, UUID trackedRepoId, Instant now) {
        Timestamp start30d = Timestamp.from(now.minus(30, ChronoUnit.DAYS));
        Timestamp nowTs = Timestamp.from(now);
        String repoCondPr = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        String repoCondC = trackedRepoId != null ? " AND c.repo_id = ? " : "";

        String sql = """
                SELECT github_id, MAX(login) AS login, MAX(occurred_at) AS last_activity_at
                FROM (
                    SELECT p.author_github_id AS github_id, p.author_login AS login,
                           GREATEST(p.created_at_gh, p.updated_at_gh, COALESCE(p.merged_at, p.updated_at_gh), COALESCE(p.closed_at, p.updated_at_gh)) AS occurred_at
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true
                      AND p.author_github_id IS NOT NULL
                      AND p.author_login NOT LIKE '%[bot]'
                      AND p.updated_at_gh BETWEEN ? AND ?
                """ + repoCondPr + """
                    UNION ALL
                    SELECT c.author_github_id AS github_id, COALESCE(c.author_login, c.author_name) AS login, c.committed_at AS occurred_at
                    FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true
                      AND c.author_github_id IS NOT NULL
                      AND COALESCE(c.author_login, '') NOT LIKE '%[bot]'
                      AND c.committed_at BETWEEN ? AND ?
                """ + repoCondC + """
                    UNION ALL
                    SELECT rv.reviewer_github_id AS github_id, rv.reviewer_login AS login, rv.submitted_at AS occurred_at
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true
                      AND rv.reviewer_github_id IS NOT NULL
                      AND rv.reviewer_login NOT LIKE '%[bot]'
                      AND rv.submitted_at BETWEEN ? AND ?
                """ + repoCondPr + """
                ) act
                GROUP BY github_id
                """;

        List<Object> params = new ArrayList<>();
        params.add(workspaceId);
        params.add(start30d);
        params.add(nowTs);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        params.add(workspaceId);
        params.add(start30d);
        params.add(nowTs);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }
        params.add(workspaceId);
        params.add(start30d);
        params.add(nowTs);
        if (trackedRepoId != null) {
            params.add(trackedRepoId);
        }

        return jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new ContributorActivitySnapshot(
                        rs.getLong("github_id"),
                        rs.getString("login"),
                        rs.getTimestamp("last_activity_at").toInstant()
                ),
                params.toArray()
        );
    }

    private List<ReviewerCountSnapshot> loadWindowReviewCounts(
            UUID workspaceId,
            UUID trackedRepoId,
            Instant now,
            int windowDays
    ) {
        Timestamp start = Timestamp.from(now.minus(windowDays, ChronoUnit.DAYS));
        Timestamp end = Timestamp.from(now);
        StringBuilder sql = new StringBuilder("""
                SELECT rv.reviewer_github_id AS github_id,
                       MAX(rv.reviewer_login) AS login,
                       COUNT(*) AS cnt,
                       MIN(rv.submitted_at) AS earliest_at
                FROM pr_review rv
                JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE rv.workspace_id = ? AND r.tracked = true
                  AND rv.reviewer_github_id IS NOT NULL
                  AND rv.reviewer_login NOT LIKE '%[bot]'
                  AND rv.submitted_at BETWEEN ? AND ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(workspaceId);
        params.add(start);
        params.add(end);
        if (trackedRepoId != null) {
            sql.append(" AND p.repo_id = ?");
            params.add(trackedRepoId);
        }
        sql.append(" GROUP BY rv.reviewer_github_id");

        return jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> new ReviewerCountSnapshot(
                        rs.getLong("github_id"),
                        rs.getString("login"),
                        rs.getInt("cnt"),
                        rs.getTimestamp("earliest_at").toInstant()
                ),
                params.toArray()
        );
    }

    private static FlagRuleType parseRuleFilter(String rule) {
        if (rule == null || rule.isBlank()) {
            return null;
        }
        try {
            return FlagRuleType.valueOf(rule.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid rule filter: " + rule);
        }
    }

    private static FlagSeverity parseSeverityFilter(String severity) {
        if (severity == null || severity.isBlank()) {
            return null;
        }
        try {
            return FlagSeverity.valueOf(severity.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid severity filter: " + severity);
        }
    }

    private static String encodeFlagCursor(FlagItem item) {
        int rank = FlagSeverity.valueOf(item.severity()).rank();
        String raw = rank + ":" + item.since().getEpochSecond() + ":" + item.since().getNano()
                + "|" + item.rule() + "|" + item.subject().key();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static FlagCursor decodeFlagCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", 3);
            if (parts.length != 3) {
                throw new IllegalArgumentException("Invalid cursor");
            }
            String[] tsParts = parts[0].split(":", 3);
            if (tsParts.length != 3) {
                throw new IllegalArgumentException("Invalid cursor");
            }
            int rank = Integer.parseInt(tsParts[0]);
            long sec = Long.parseLong(tsParts[1]);
            int nano = Integer.parseInt(tsParts[2]);
            return new FlagCursor(rank, Instant.ofEpochSecond(sec, nano), parts[1], parts[2]);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid cursor");
        }
    }

    private static int compareToCursor(FlagItem item, FlagCursor cursor) {
        int itemRank = FlagSeverity.valueOf(item.severity()).rank();
        int cmp = Integer.compare(cursor.severityRank(), itemRank); // descending rank
        if (cmp != 0) {
            return cmp;
        }
        cmp = item.since().compareTo(cursor.since()); // ascending since
        if (cmp != 0) {
            return cmp;
        }
        cmp = item.rule().compareTo(cursor.rule());
        if (cmp != 0) {
            return cmp;
        }
        return item.subject().key().compareTo(cursor.subjectKey());
    }

    private record FlagCursor(int severityRank, Instant since, String rule, String subjectKey) {
    }
}
