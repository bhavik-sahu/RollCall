package com.rollcall.github;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

public interface GitHubClient {

    GitHubInstallationInfo getInstallation(long installationId);

    Optional<GitHubInstallationDiagnostics> getInstallationDiagnostics(long installationId);

    default void beginApiCallCount() {
    }

    default int currentApiCallCount() {
        return 0;
    }

    default void endApiCallCount() {
    }

    List<GitHubRepoInfo> listInstallationRepositories(long installationId);

    String exchangeUserCode(String code);

    List<GitHubInstallationInfo> listUserInstallations(String userToken);

    List<GitHubPullRequestInfo> listPullRequests(
            long installationId,
            String fullName,
            Instant updatedSince,
            int maxPrs
    );

    GitHubPullRequestInfo getPullRequest(long installationId, String fullName, int number);

    List<GitHubReviewInfo> listPullRequestReviews(long installationId, String fullName, int number);

    List<GitHubCommitInfo> listCommits(
            long installationId,
            String fullName,
            Instant since,
            int maxCommits
    );

    List<String> getCommitFilePaths(long installationId, String fullName, String sha);

    List<GitHubIssueInfo> listIssues(
            long installationId,
            String fullName,
            Instant since,
            int maxIssues
    );

    List<GitHubCheckRunInfo> listCheckRunsForRef(long installationId, String fullName, String sha);

    OptionalInt getLastRateLimitRemaining(long installationId);

    record GitHubInstallationInfo(
            long installationId,
            String accountLogin,
            long accountId,
            String accountType,
            String repositorySelection
    ) {
    }

    record GitHubInstallationDiagnostics(
            long installationId,
            String repositorySelection,
            Map<String, String> permissions,
            List<String> events,
            Instant suspendedAt
    ) {
    }

    record GitHubRepoInfo(
            long githubRepoId,
            String fullName,
            boolean isPrivate,
            String defaultBranch
    ) {
    }

    record GitHubUserRef(
            Long id,
            String login,
            String type
    ) {
    }

    record GitHubPullRequestInfo(
            long githubPrId,
            int number,
            String title,
            String state,
            boolean draft,
            GitHubUserRef author,
            String baseRef,
            String headRef,
            String headSha,
            int additions,
            int deletions,
            int changedFiles,
            Instant createdAt,
            Instant updatedAt,
            Instant closedAt,
            Instant mergedAt,
            String mergedByLogin
    ) {
    }

    record GitHubReviewInfo(
            long githubReviewId,
            GitHubUserRef reviewer,
            String state,
            Instant submittedAt
    ) {
    }

    record GitHubCommitInfo(
            String sha,
            GitHubUserRef author,
            String authorName,
            String message,
            Instant committedAt,
            int parentCount,
            List<String> filePaths
    ) {
    }

    record GitHubIssueInfo(
            long githubIssueId,
            int number,
            String title,
            String state,
            GitHubUserRef author,
            List<String> assigneeLogins,
            List<String> labels,
            Instant createdAt,
            Instant updatedAt,
            Instant closedAt,
            boolean isPullRequest
    ) {
    }

    record GitHubCheckRunInfo(
            long githubCheckRunId,
            String headSha,
            String name,
            String status,
            String conclusion,
            Instant completedAt,
            Instant startedAt
    ) {
    }
}
