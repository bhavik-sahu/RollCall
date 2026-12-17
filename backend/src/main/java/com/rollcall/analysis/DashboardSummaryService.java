package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.DailyDoublePoint;
import com.rollcall.analysis.FlagsDtos.DailyMetricPoint;
import com.rollcall.analysis.FlagsDtos.DashboardSummaryResponse;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.analysis.FlagsDtos.FlagSeverity;
import com.rollcall.analysis.FlagsDtos.StatusDistribution;
import com.rollcall.report.ReadApiQuerySupport;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import com.rollcall.report.ReadApiQuerySupport.DateRange;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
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
public class DashboardSummaryService {

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final FlagsService flagsService;

    public DashboardSummaryService(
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
    public DashboardSummaryResponse getSummary(UUID workspaceId, UUID repoId, Instant from, Instant to) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        UUID trackedRepoId = querySupport.resolveTrackedRepoId(workspaceId, repoId);
        DateRange range = querySupport.resolveDateRange(from, to);

        List<FlagItem> activeFlags = flagsService.evaluateWorkspaceFlags(workspaceId, trackedRepoId, caller, false);
        Map<String, Integer> flagsBySeverity = new LinkedHashMap<>();
        for (FlagSeverity sev : FlagSeverity.values()) {
            flagsBySeverity.put(sev.name(), 0);
        }
        Map<String, Integer> flagsByRule = new LinkedHashMap<>();
        for (FlagRuleType rule : FlagRuleType.values()) {
            if (caller.isPm() || rule.isPrRule()) {
                flagsByRule.put(rule.name(), 0);
            }
        }
        for (FlagItem f : activeFlags) {
            flagsBySeverity.merge(f.severity(), 1, Integer::sum);
            flagsByRule.merge(f.rule(), 1, Integer::sum);
        }

        LocalDate startDay = LocalDate.ofInstant(range.from(), ZoneOffset.UTC);
        LocalDate endDay = LocalDate.ofInstant(range.to(), ZoneOffset.UTC);

        if (!caller.isPm() && caller.githubId() == null) {
            return new DashboardSummaryResponse(
                    0, 0, 0, null, null, flagsBySeverity, flagsByRule,
                    fillDailyCounts(startDay, endDay, Map.of()),
                    fillDailyMedians(startDay, endDay, Map.of()),
                    new StatusDistribution(0, 0, 0, 0, 0, 0, 0)
            );
        }

        Timestamp fromTs = Timestamp.from(range.from());
        Timestamp toTs = Timestamp.from(range.to());
        String repoCond = trackedRepoId != null ? " AND p.repo_id = ? " : "";
        String authorCond = !caller.isPm() ? " AND p.author_github_id = ? " : "";

        // 1. Aggregate KPI counts
        List<Object> kpiParams = new ArrayList<>();
        kpiParams.add(fromTs);
        kpiParams.add(toTs);
        kpiParams.add(workspaceId);
        if (trackedRepoId != null) {
            kpiParams.add(trackedRepoId);
        }
        if (!caller.isPm()) {
            kpiParams.add(caller.githubId());
        }
        int[] kpiCounts = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE p.merged_at BETWEEN ? AND ?) AS merged_in_range,
                       COUNT(*) FILTER (WHERE p.state = 'open') AS open_prs,
                       COUNT(*) FILTER (
                           WHERE p.state = 'open' AND p.draft = false
                             AND NOT EXISTS (
                                 SELECT 1 FROM pr_review rv
                                 WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                             )
                       ) AS waiting_for_review
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND r.tracked = true
                """ + repoCond + authorCond,
                (rs, rowNum) -> new int[]{
                        rs.getInt("merged_in_range"),
                        rs.getInt("open_prs"),
                        rs.getInt("waiting_for_review")
                },
                kpiParams.toArray()
        );

        // 2. First-review turnaround for PRs opened in range
        List<Object> turnaroundParams = new ArrayList<>();
        turnaroundParams.add(workspaceId);
        turnaroundParams.add(fromTs);
        turnaroundParams.add(toTs);
        if (trackedRepoId != null) {
            turnaroundParams.add(trackedRepoId);
        }
        if (!caller.isPm()) {
            turnaroundParams.add(caller.githubId());
        }

        List<Double> allTurnarounds = new ArrayList<>();
        Map<LocalDate, List<Double>> turnaroundsByDay = new HashMap<>();
        jdbcTemplate.query("""
                SELECT p.created_at_gh,
                       EXTRACT(EPOCH FROM (fr.first_review_at - p.created_at_gh)) / 3600.0 AS hours
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                JOIN LATERAL (
                    SELECT MIN(rv.submitted_at) AS first_review_at
                    FROM pr_review rv
                    WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                ) fr ON fr.first_review_at IS NOT NULL
                WHERE p.workspace_id = ? AND r.tracked = true
                  AND p.created_at_gh BETWEEN ? AND ?
                """ + repoCond + authorCond,
                rs -> {
                    double hrs = Math.max(0.0, rs.getDouble("hours"));
                    allTurnarounds.add(hrs);
                    LocalDate day = LocalDate.ofInstant(rs.getTimestamp("created_at_gh").toInstant(), ZoneOffset.UTC);
                    turnaroundsByDay.computeIfAbsent(day, ignored -> new ArrayList<>()).add(hrs);
                },
                turnaroundParams.toArray()
        );

        Double medianTurnaround = computeMedian(allTurnarounds);
        Double averageTurnaround = computeAverage(allTurnarounds);

        // 3. Merged per day
        List<Object> mergedDayParams = new ArrayList<>();
        mergedDayParams.add(workspaceId);
        mergedDayParams.add(fromTs);
        mergedDayParams.add(toTs);
        if (trackedRepoId != null) {
            mergedDayParams.add(trackedRepoId);
        }
        if (!caller.isPm()) {
            mergedDayParams.add(caller.githubId());
        }
        Map<LocalDate, Long> mergedByDay = new HashMap<>();
        jdbcTemplate.query("""
                SELECT (p.merged_at AT TIME ZONE 'UTC')::date AS merged_day, COUNT(*) AS cnt
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND r.tracked = true
                  AND p.merged_at BETWEEN ? AND ?
                """ + repoCond + authorCond + """
                GROUP BY (p.merged_at AT TIME ZONE 'UTC')::date
                """,
                rs -> {
                    mergedByDay.put(rs.getObject("merged_day", LocalDate.class), rs.getLong("cnt"));
                },
                mergedDayParams.toArray()
        );

        // 4. Status distribution for PRs with activity in range
        List<Object> distParams = new ArrayList<>();
        distParams.add(workspaceId);
        if (trackedRepoId != null) {
            distParams.add(trackedRepoId);
        }
        if (!caller.isPm()) {
            distParams.add(caller.githubId());
        }
        for (int i = 0; i < 5; i++) {
            distParams.add(fromTs);
            distParams.add(toTs);
        }
        StatusDistribution dist = jdbcTemplate.queryForObject("""
                SELECT
                    COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = false AND lr.latest_state IS NULL) AS open_cnt,
                    COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = false AND lr.latest_state IN ('COMMENTED', 'DISMISSED')) AS in_review_cnt,
                    COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = false AND lr.latest_state = 'APPROVED') AS approved_cnt,
                    COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = false AND lr.latest_state = 'CHANGES_REQUESTED') AS changes_req_cnt,
                    COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = true) AS draft_cnt,
                    COUNT(*) FILTER (WHERE p.state = 'merged') AS merged_cnt,
                    COUNT(*) FILTER (WHERE p.state = 'closed') AS closed_cnt
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                LEFT JOIN LATERAL (
                    SELECT rv.state AS latest_state
                    FROM pr_review rv
                    WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                    ORDER BY rv.submitted_at DESC, rv.id DESC
                    LIMIT 1
                ) lr ON true
                WHERE p.workspace_id = ? AND r.tracked = true
                """ + repoCond + authorCond + """
                  AND (
                      (p.created_at_gh BETWEEN ? AND ?)
                      OR (p.updated_at_gh BETWEEN ? AND ?)
                      OR (p.merged_at BETWEEN ? AND ?)
                      OR (p.closed_at BETWEEN ? AND ?)
                      OR EXISTS (
                          SELECT 1 FROM pr_review rv
                          WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                            AND rv.submitted_at BETWEEN ? AND ?
                      )
                  )
                """,
                (rs, rowNum) -> new StatusDistribution(
                        rs.getInt("open_cnt"),
                        rs.getInt("in_review_cnt"),
                        rs.getInt("approved_cnt"),
                        rs.getInt("changes_req_cnt"),
                        rs.getInt("draft_cnt"),
                        rs.getInt("merged_cnt"),
                        rs.getInt("closed_cnt")
                ),
                distParams.toArray()
        );

        return new DashboardSummaryResponse(
                kpiCounts[0],
                kpiCounts[1],
                kpiCounts[2],
                medianTurnaround,
                averageTurnaround,
                flagsBySeverity,
                flagsByRule,
                fillDailyCounts(startDay, endDay, mergedByDay),
                fillDailyMedians(startDay, endDay, turnaroundsByDay),
                dist
        );
    }

    private static List<DailyMetricPoint> fillDailyCounts(
            LocalDate start,
            LocalDate end,
            Map<LocalDate, Long> counts
    ) {
        List<DailyMetricPoint> points = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            points.add(new DailyMetricPoint(d, counts.getOrDefault(d, 0L)));
        }
        return points;
    }

    private static List<DailyDoublePoint> fillDailyMedians(
            LocalDate start,
            LocalDate end,
            Map<LocalDate, List<Double>> valuesByDay
    ) {
        List<DailyDoublePoint> points = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            points.add(new DailyDoublePoint(d, computeMedian(valuesByDay.getOrDefault(d, List.of()))));
        }
        return points;
    }

    private static Double computeMedian(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        double raw = (n % 2 == 1)
                ? sorted.get(n / 2)
                : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        return round2(raw);
    }

    private static Double computeAverage(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        double sum = 0.0;
        for (double v : values) {
            sum += v;
        }
        return round2(sum / values.size());
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
