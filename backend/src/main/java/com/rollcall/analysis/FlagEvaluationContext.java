package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.WorkspaceSettingsResponse;
import com.rollcall.report.ReadApiDtos.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record FlagEvaluationContext(
        UUID workspaceId,
        UUID trackedRepoId,
        boolean pmView,
        Instant now,
        WorkspaceSettingsResponse settings,
        List<OpenPrSnapshot> openPrs,
        Map<UUID, LatestReviewSnapshot> latestReviewByPr,
        Map<String, List<LatestCheckRunSnapshot>> latestChecksByRepoSha,
        List<ContributorActivitySnapshot> recentContributors,
        List<ReviewerCountSnapshot> windowReviewCounts,
        int windowTotalReviews
) {
    public record OpenPrSnapshot(
            UUID id,
            RepoRef repo,
            int number,
            String title,
            Long authorGithubId,
            String authorLogin,
            String headSha,
            int additions,
            int deletions,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record LatestReviewSnapshot(
            String state,
            Instant submittedAt
    ) {
    }

    public record LatestCheckRunSnapshot(
            String name,
            String status,
            String conclusion,
            Instant updatedAt
    ) {
    }

    public record ContributorActivitySnapshot(
            long githubId,
            String login,
            Instant lastActivityAt
    ) {
    }

    public record ReviewerCountSnapshot(
            long githubId,
            String login,
            int reviewCount,
            Instant earliestReviewAt
    ) {
    }
}
