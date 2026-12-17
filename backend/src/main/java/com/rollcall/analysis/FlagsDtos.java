package com.rollcall.analysis;

import com.rollcall.report.ReadApiDtos.PrRef;
import com.rollcall.report.ReadApiDtos.RepoRef;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class FlagsDtos {

    private FlagsDtos() {
    }

    public enum FlagRuleType {
        STALE_REVIEW,
        FAILING_CI,
        LARGE_PR,
        CHANGES_REQUESTED_STALE,
        QUIET_CONTRIBUTOR,
        REVIEW_BOTTLENECK;

        public boolean isPrRule() {
            return this != QUIET_CONTRIBUTOR && this != REVIEW_BOTTLENECK;
        }
    }

    public enum FlagSeverity {
        HIGH(3),
        MEDIUM(2),
        LOW(1);

        private final int rank;

        FlagSeverity(int rank) {
            this.rank = rank;
        }

        public int rank() {
            return rank;
        }
    }

    public enum FlagSubjectType {
        PR,
        CONTRIBUTOR,
        REPO
    }

    public record FlagSubject(
            FlagSubjectType type,
            String key,
            String label
    ) {
    }

    public record FlagItem(
            String rule,
            String severity,
            RepoRef repo,
            FlagSubject subject,
            Instant since,
            String detail,
            PrRef pr,
            boolean dismissed
    ) {
    }

    public record DismissFlagRequest(
            @NotBlank String rule,
            @NotBlank String subjectKey
    ) {
    }

    public record WorkspaceSettingsResponse(
            int staleReviewDays,
            int largePrLines,
            int quietDays,
            int changesRequestedStaleDays,
            int bottleneckSharePercent,
            int bottleneckMinReviews,
            int bottleneckWindowDays,
            Instant updatedAt
    ) {
    }

    public record UpdateSettingsRequest(
            @Min(1) @Max(90) Integer staleReviewDays,
            @Min(50) @Max(10000) Integer largePrLines,
            @Min(1) @Max(90) Integer quietDays,
            @Min(1) @Max(90) Integer changesRequestedStaleDays,
            @Min(30) @Max(100) Integer bottleneckSharePercent,
            @Min(1) @Max(1000) Integer bottleneckMinReviews,
            @Min(1) @Max(90) Integer bottleneckWindowDays
    ) {
    }

    public record DailyMetricPoint(
            LocalDate date,
            long count
    ) {
    }

    public record DailyDoublePoint(
            LocalDate date,
            Double hours
    ) {
    }

    public record StatusDistribution(
            int open,
            int inReview,
            int approved,
            int changesRequested,
            int draft,
            int merged,
            int closed
    ) {
    }

    public record DashboardSummaryResponse(
            int mergedInRange,
            int openPrs,
            int waitingForReview,
            Double medianReviewTurnaroundHours,
            Double averageReviewTurnaroundHours,
            Map<String, Integer> flagsBySeverity,
            Map<String, Integer> flagsByRule,
            List<DailyMetricPoint> mergedPerDay,
            List<DailyDoublePoint> medianFirstReviewHoursPerDay,
            StatusDistribution statusDistribution
    ) {
    }

    public record StandupPrEntry(
            PrRef pr,
            String title
    ) {
    }

    public record StandupBlockerEntry(
            String rule,
            String severity,
            String detail,
            PrRef pr,
            String title
    ) {
    }

    public record StandupPersonGroup(
            Long githubId,
            String login,
            String displayName,
            List<StandupPrEntry> shipped,
            List<StandupPrEntry> inProgress,
            List<StandupBlockerEntry> blockers
    ) {
    }

    public record StandupRepoGroup(
            UUID id,
            String fullName,
            List<StandupPersonGroup> people
    ) {
    }

    public record StandupDigestResponse(
            Instant from,
            Instant to,
            List<StandupRepoGroup> repos
    ) {
    }
}
