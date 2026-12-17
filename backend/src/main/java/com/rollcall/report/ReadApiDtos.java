package com.rollcall.report;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ReadApiDtos {

    private ReadApiDtos() {
    }

    public record CursorPage<T>(
            List<T> items,
            String nextCursor
    ) {
    }

    public record RepoRef(
            UUID id,
            String fullName
    ) {
    }

    public record AuthorRef(
            Long githubId,
            String login,
            boolean memberLinked
    ) {
    }

    public record ActorRef(
            Long githubId,
            String login
    ) {
    }

    public record PrRef(
            UUID id,
            int number
    ) {
    }

    public record ReviewSummary(
            int approvals,
            int changesRequested,
            int comments,
            List<String> reviewers
    ) {
    }

    public record PullRequestItem(
            UUID id,
            RepoRef repo,
            int number,
            String title,
            String state,
            boolean draft,
            AuthorRef author,
            String headRef,
            String baseRef,
            int additions,
            int deletions,
            int changedFiles,
            Instant createdAt,
            Instant updatedAt,
            Instant mergedAt,
            Instant closedAt,
            long ageDays,
            String ciStatus,
            ReviewSummary reviewSummary
    ) {
    }

    public record PrReviewDetail(
            ActorRef reviewer,
            String state,
            Instant submittedAt
    ) {
    }

    public record PrCommitDetail(
            String shortSha,
            String sha,
            String subject,
            ActorRef author,
            Instant committedAt
    ) {
    }

    public record PrCheckRunDetail(
            String name,
            String status,
            String conclusion
    ) {
    }

    public record PullRequestDetail(
            UUID id,
            RepoRef repo,
            int number,
            String title,
            String state,
            boolean draft,
            AuthorRef author,
            String headRef,
            String baseRef,
            int additions,
            int deletions,
            int changedFiles,
            Instant createdAt,
            Instant updatedAt,
            Instant mergedAt,
            Instant closedAt,
            long ageDays,
            String ciStatus,
            ReviewSummary reviewSummary,
            List<PrReviewDetail> reviews,
            List<PrCommitDetail> commits,
            List<PrCheckRunDetail> checkRuns
    ) {
    }

    public record ContributorCounts(
            int prsOpened,
            int prsMerged,
            int reviewsGiven,
            int commits,
            int openPrs
    ) {
    }

    public record TeamContributorPm(
            long githubId,
            String login,
            String displayName,
            String avatarUrl,
            boolean memberLinked,
            String role,
            List<RepoRef> repos,
            Instant lastActivityAt,
            ContributorCounts counts,
            long daysSinceLastActivity
    ) {
    }

    public record TeamContributorDev(
            long githubId,
            String login,
            String displayName,
            String avatarUrl,
            List<RepoRef> repos
    ) {
    }

    public record ActivityItem(
            String type,
            Instant occurredAt,
            RepoRef repo,
            ActorRef actor,
            String title,
            PrRef pr,
            String refSha
    ) {
    }

    public record DeveloperProfileHeader(
            long githubId,
            String login,
            String displayName,
            String avatarUrl,
            boolean memberLinked,
            String role,
            List<RepoRef> repos,
            Instant lastActivityAt,
            ContributorCounts counts
    ) {
    }

    public record DeveloperReviewItem(
            UUID id,
            RepoRef repo,
            PrRef pr,
            String prTitle,
            String state,
            Instant submittedAt
    ) {
    }

    public record DeveloperProfileResponse(
            DeveloperProfileHeader header,
            CursorPage<ActivityItem> timeline,
            CursorPage<PullRequestItem> pullRequests,
            CursorPage<DeveloperReviewItem> reviews
    ) {
    }

    public record RepoSummaryItem(
            UUID id,
            String fullName,
            int openPrs,
            int mergedInRange,
            int waitingForReview,
            int failingCi,
            int contributorsCount
    ) {
    }
}
