package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.UpdateSettingsRequest;
import com.rollcall.analysis.FlagsDtos.WorkspaceSettingsResponse;
import com.rollcall.report.ReadApiQuerySupport;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkspaceSettingsService {

    public static final int DEFAULT_STALE_REVIEW_DAYS = 2;
    public static final int DEFAULT_LARGE_PR_LINES = 800;
    public static final int DEFAULT_QUIET_DAYS = 3;
    public static final int DEFAULT_CHANGES_REQUESTED_STALE_DAYS = 3;
    public static final int DEFAULT_BOTTLENECK_SHARE_PERCENT = 60;
    public static final int DEFAULT_BOTTLENECK_MIN_REVIEWS = 10;
    public static final int DEFAULT_BOTTLENECK_WINDOW_DAYS = 14;

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final Clock clock;

    public WorkspaceSettingsService(
            JdbcTemplate jdbcTemplate,
            ReadApiQuerySupport querySupport,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public WorkspaceSettingsResponse getSettings(UUID workspaceId) {
        querySupport.resolveCaller(workspaceId);
        return loadSettings(workspaceId);
    }

    public WorkspaceSettingsResponse loadSettings(UUID workspaceId) {
        List<WorkspaceSettingsResponse> rows = jdbcTemplate.query("""
                SELECT stale_review_days, large_pr_lines, quiet_days,
                       changes_requested_stale_days, bottleneck_share_percent,
                       bottleneck_min_reviews, bottleneck_window_days, updated_at
                FROM workspace_settings
                WHERE workspace_id = ?
                """,
                (rs, rowNum) -> new WorkspaceSettingsResponse(
                        rs.getInt("stale_review_days"),
                        rs.getInt("large_pr_lines"),
                        rs.getInt("quiet_days"),
                        rs.getInt("changes_requested_stale_days"),
                        rs.getInt("bottleneck_share_percent"),
                        rs.getInt("bottleneck_min_reviews"),
                        rs.getInt("bottleneck_window_days"),
                        rs.getTimestamp("updated_at").toInstant()
                ),
                workspaceId
        );
        if (!rows.isEmpty()) {
            return rows.get(0);
        }
        return new WorkspaceSettingsResponse(
                DEFAULT_STALE_REVIEW_DAYS,
                DEFAULT_LARGE_PR_LINES,
                DEFAULT_QUIET_DAYS,
                DEFAULT_CHANGES_REQUESTED_STALE_DAYS,
                DEFAULT_BOTTLENECK_SHARE_PERCENT,
                DEFAULT_BOTTLENECK_MIN_REVIEWS,
                DEFAULT_BOTTLENECK_WINDOW_DAYS,
                null
        );
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public WorkspaceSettingsResponse updateSettings(UUID workspaceId, UpdateSettingsRequest req) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        WorkspaceSettingsResponse current = loadSettings(workspaceId);

        int staleReviewDays = req.staleReviewDays() != null ? req.staleReviewDays() : current.staleReviewDays();
        int largePrLines = req.largePrLines() != null ? req.largePrLines() : current.largePrLines();
        int quietDays = req.quietDays() != null ? req.quietDays() : current.quietDays();
        int changesRequestedStaleDays = req.changesRequestedStaleDays() != null
                ? req.changesRequestedStaleDays() : current.changesRequestedStaleDays();
        int bottleneckSharePercent = req.bottleneckSharePercent() != null
                ? req.bottleneckSharePercent() : current.bottleneckSharePercent();
        int bottleneckMinReviews = req.bottleneckMinReviews() != null
                ? req.bottleneckMinReviews() : current.bottleneckMinReviews();
        int bottleneckWindowDays = req.bottleneckWindowDays() != null
                ? req.bottleneckWindowDays() : current.bottleneckWindowDays();

        Instant now = clock.instant();
        jdbcTemplate.update("""
                INSERT INTO workspace_settings (
                    workspace_id, stale_review_days, large_pr_lines, quiet_days,
                    changes_requested_stale_days, bottleneck_share_percent,
                    bottleneck_min_reviews, bottleneck_window_days, updated_by, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (workspace_id) DO UPDATE SET
                    stale_review_days = EXCLUDED.stale_review_days,
                    large_pr_lines = EXCLUDED.large_pr_lines,
                    quiet_days = EXCLUDED.quiet_days,
                    changes_requested_stale_days = EXCLUDED.changes_requested_stale_days,
                    bottleneck_share_percent = EXCLUDED.bottleneck_share_percent,
                    bottleneck_min_reviews = EXCLUDED.bottleneck_min_reviews,
                    bottleneck_window_days = EXCLUDED.bottleneck_window_days,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = EXCLUDED.updated_at
                """,
                workspaceId,
                staleReviewDays,
                largePrLines,
                quietDays,
                changesRequestedStaleDays,
                bottleneckSharePercent,
                bottleneckMinReviews,
                bottleneckWindowDays,
                caller.memberId(),
                Timestamp.from(now)
        );

        return new WorkspaceSettingsResponse(
                staleReviewDays,
                largePrLines,
                quietDays,
                changesRequestedStaleDays,
                bottleneckSharePercent,
                bottleneckMinReviews,
                bottleneckWindowDays,
                now
        );
    }
}
