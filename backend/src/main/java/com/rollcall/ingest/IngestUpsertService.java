package com.rollcall.ingest;

import com.rollcall.github.GitHubClient.GitHubCheckRunInfo;
import com.rollcall.github.GitHubClient.GitHubCommitInfo;
import com.rollcall.github.GitHubClient.GitHubIssueInfo;
import com.rollcall.github.GitHubClient.GitHubPullRequestInfo;
import com.rollcall.github.GitHubClient.GitHubReviewInfo;
import java.sql.Array;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IngestUpsertService {

    private final JdbcTemplate jdbcTemplate;
    private final IngestFilters filters;

    public IngestUpsertService(JdbcTemplate jdbcTemplate, IngestFilters filters) {
        this.jdbcTemplate = jdbcTemplate;
        this.filters = filters;
    }

    @Transactional
    public UUID upsertPullRequest(UUID workspaceId, UUID repoId, GitHubPullRequestInfo pr) {
        String title = filters.truncate(pr.title(), 300);
        String state = pr.mergedAt() != null ? "merged" : (pr.state() != null ? pr.state().toLowerCase() : "open");
        if (!state.equals("open") && !state.equals("closed") && !state.equals("merged")) {
            state = "open";
        }
        Long authorId = pr.author() != null ? pr.author().id() : null;
        String authorLogin = pr.author() != null && pr.author().login() != null ? pr.author().login() : "unknown";
        Instant now = Instant.now();

        jdbcTemplate.update("""
                INSERT INTO pull_request (
                    id, workspace_id, repo_id, github_pr_id, number, title, state, draft,
                    author_github_id, author_login, base_ref, head_ref, head_sha,
                    additions, deletions, changed_files,
                    created_at_gh, updated_at_gh, closed_at, merged_at, merged_by_login,
                    created_at, updated_at
                )
                VALUES (
                    ?, ?, ?, ?, ?, ?, ?, ?,
                    ?, ?, ?, ?, ?,
                    ?, ?, ?,
                    ?, ?, ?, ?, ?,
                    ?, ?
                )
                ON CONFLICT (workspace_id, repo_id, github_pr_id) DO UPDATE SET
                    number = EXCLUDED.number,
                    title = EXCLUDED.title,
                    state = EXCLUDED.state,
                    draft = EXCLUDED.draft,
                    author_github_id = COALESCE(EXCLUDED.author_github_id, pull_request.author_github_id),
                    author_login = EXCLUDED.author_login,
                    base_ref = EXCLUDED.base_ref,
                    head_ref = EXCLUDED.head_ref,
                    head_sha = EXCLUDED.head_sha,
                    additions = CASE WHEN EXCLUDED.additions > 0 OR EXCLUDED.deletions > 0 OR EXCLUDED.changed_files > 0
                                     THEN EXCLUDED.additions ELSE pull_request.additions END,
                    deletions = CASE WHEN EXCLUDED.additions > 0 OR EXCLUDED.deletions > 0 OR EXCLUDED.changed_files > 0
                                     THEN EXCLUDED.deletions ELSE pull_request.deletions END,
                    changed_files = CASE WHEN EXCLUDED.additions > 0 OR EXCLUDED.deletions > 0 OR EXCLUDED.changed_files > 0
                                         THEN EXCLUDED.changed_files ELSE pull_request.changed_files END,
                    updated_at_gh = EXCLUDED.updated_at_gh,
                    closed_at = EXCLUDED.closed_at,
                    merged_at = EXCLUDED.merged_at,
                    merged_by_login = COALESCE(EXCLUDED.merged_by_login, pull_request.merged_by_login),
                    updated_at = EXCLUDED.updated_at
                WHERE (
                    pull_request.state <> 'merged'
                    AND (
                        EXCLUDED.updated_at_gh > pull_request.updated_at_gh
                        OR (EXCLUDED.updated_at_gh = pull_request.updated_at_gh AND EXCLUDED.state = 'merged')
                        OR (EXCLUDED.updated_at_gh = pull_request.updated_at_gh AND EXCLUDED.state = pull_request.state)
                    )
                ) OR (
                    pull_request.state = 'merged'
                    AND EXCLUDED.state = 'merged'
                    AND EXCLUDED.updated_at_gh >= pull_request.updated_at_gh
                )
                """,
                UUID.randomUUID(), workspaceId, repoId, pr.githubPrId(), pr.number(), title, state, pr.draft(),
                authorId, authorLogin, nonNull(pr.baseRef()), nonNull(pr.headRef()), nonNull(pr.headSha()),
                pr.additions(), pr.deletions(), pr.changedFiles(),
                ts(pr.createdAt() != null ? pr.createdAt() : now),
                ts(pr.updatedAt() != null ? pr.updatedAt() : now),
                ts(pr.closedAt()),
                ts(pr.mergedAt()),
                pr.mergedByLogin(),
                ts(now),
                ts(now)
        );

        return jdbcTemplate.queryForObject(
                "SELECT id FROM pull_request WHERE workspace_id = ? AND repo_id = ? AND github_pr_id = ?",
                UUID.class,
                workspaceId, repoId, pr.githubPrId()
        );
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findPullRequestIdByGithubPrId(UUID workspaceId, UUID repoId, long githubPrId) {
        List<UUID> ids = jdbcTemplate.query(
                "SELECT id FROM pull_request WHERE workspace_id = ? AND repo_id = ? AND github_pr_id = ?",
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                workspaceId, repoId, githubPrId
        );
        return ids.stream().findFirst();
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findPullRequestIdByHeadSha(UUID workspaceId, UUID repoId, String headSha) {
        if (headSha == null || headSha.isBlank()) {
            return Optional.empty();
        }
        List<UUID> ids = jdbcTemplate.query(
                "SELECT id FROM pull_request WHERE workspace_id = ? AND repo_id = ? AND head_sha = ? ORDER BY updated_at_gh DESC LIMIT 1",
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                workspaceId, repoId, headSha
        );
        return ids.stream().findFirst();
    }

    @Transactional
    public void upsertPrReview(UUID workspaceId, UUID pullRequestId, GitHubReviewInfo review) {
        Long reviewerId = review.reviewer() != null ? review.reviewer().id() : null;
        String reviewerLogin = review.reviewer() != null && review.reviewer().login() != null
                ? review.reviewer().login() : "unknown";
        String state = normalizeReviewState(review.state());
        Instant submittedAt = review.submittedAt() != null ? review.submittedAt() : Instant.now();

        jdbcTemplate.update("""
                INSERT INTO pr_review (
                    id, workspace_id, pull_request_id, github_review_id,
                    reviewer_github_id, reviewer_login, state, submitted_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (workspace_id, github_review_id) DO UPDATE SET
                    pull_request_id = EXCLUDED.pull_request_id,
                    reviewer_github_id = COALESCE(EXCLUDED.reviewer_github_id, pr_review.reviewer_github_id),
                    reviewer_login = EXCLUDED.reviewer_login,
                    state = EXCLUDED.state,
                    submitted_at = EXCLUDED.submitted_at
                WHERE EXCLUDED.submitted_at >= pr_review.submitted_at
                """,
                UUID.randomUUID(), workspaceId, pullRequestId, review.githubReviewId(),
                reviewerId, reviewerLogin, state, ts(submittedAt)
        );
    }

    @Transactional
    public void upsertCommit(
            UUID workspaceId,
            UUID repoId,
            GitHubCommitInfo commit,
            UUID pullRequestId,
            String branch
    ) {
        Long authorId = commit.author() != null ? commit.author().id() : null;
        String authorLogin = commit.author() != null ? commit.author().login() : null;
        String authorName = commit.authorName() != null && !commit.authorName().isBlank()
                ? commit.authorName()
                : (authorLogin != null ? authorLogin : "unknown");
        String subject = filters.firstLineTruncated(commit.message(), 200);
        Instant committedAt = commit.committedAt() != null ? commit.committedAt() : Instant.now();

        jdbcTemplate.update("""
                INSERT INTO commit (
                    id, workspace_id, repo_id, sha, author_github_id, author_login,
                    author_name, message_subject, committed_at, pull_request_id, branch
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (workspace_id, repo_id, sha) DO UPDATE SET
                    pull_request_id = COALESCE(commit.pull_request_id, EXCLUDED.pull_request_id),
                    branch = COALESCE(commit.branch, EXCLUDED.branch)
                """,
                UUID.randomUUID(), workspaceId, repoId, commit.sha(), authorId, authorLogin,
                authorName, subject, ts(committedAt), pullRequestId, branch
        );
    }

    @Transactional
    public void upsertCheckRun(UUID workspaceId, UUID repoId, GitHubCheckRunInfo checkRun) {
        Instant updatedAt = checkRun.completedAt() != null
                ? checkRun.completedAt()
                : (checkRun.startedAt() != null ? checkRun.startedAt() : Instant.now());

        jdbcTemplate.update("""
                INSERT INTO check_run (
                    id, workspace_id, repo_id, github_check_run_id, head_sha,
                    name, status, conclusion, completed_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (workspace_id, github_check_run_id) DO UPDATE SET
                    head_sha = EXCLUDED.head_sha,
                    name = EXCLUDED.name,
                    status = EXCLUDED.status,
                    conclusion = EXCLUDED.conclusion,
                    completed_at = EXCLUDED.completed_at,
                    updated_at = EXCLUDED.updated_at
                WHERE EXCLUDED.updated_at >= check_run.updated_at
                """,
                UUID.randomUUID(), workspaceId, repoId, checkRun.githubCheckRunId(), checkRun.headSha(),
                checkRun.name(), checkRun.status(), checkRun.conclusion(), ts(checkRun.completedAt()), ts(updatedAt)
        );
    }

    @Transactional
    public void upsertIssue(UUID workspaceId, UUID repoId, GitHubIssueInfo issue) {
        String title = filters.truncate(issue.title(), 300);
        String authorLogin = issue.author() != null && issue.author().login() != null
                ? issue.author().login() : "unknown";
        Instant now = Instant.now();
        Instant createdAt = issue.createdAt() != null ? issue.createdAt() : now;
        Instant updatedAt = issue.updatedAt() != null ? issue.updatedAt() : now;
        String[] assignees = issue.assigneeLogins() != null
                ? issue.assigneeLogins().toArray(String[]::new) : new String[0];
        String[] labels = issue.labels() != null
                ? issue.labels().toArray(String[]::new) : new String[0];

        jdbcTemplate.update(connection -> {
            var ps = connection.prepareStatement("""
                    INSERT INTO issue (
                        id, workspace_id, repo_id, github_issue_id, number, title, state,
                        author_login, assignee_logins, labels, created_at_gh, updated_at_gh, closed_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (workspace_id, repo_id, github_issue_id) DO UPDATE SET
                        title = EXCLUDED.title,
                        state = EXCLUDED.state,
                        assignee_logins = EXCLUDED.assignee_logins,
                        labels = EXCLUDED.labels,
                        updated_at_gh = EXCLUDED.updated_at_gh,
                        closed_at = EXCLUDED.closed_at
                    WHERE EXCLUDED.updated_at_gh >= issue.updated_at_gh
                    """);
            Array assigneeArray = connection.createArrayOf("text", assignees);
            Array labelArray = connection.createArrayOf("text", labels);
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, workspaceId);
            ps.setObject(3, repoId);
            ps.setLong(4, issue.githubIssueId());
            ps.setInt(5, issue.number());
            ps.setString(6, title);
            ps.setString(7, issue.state() != null ? issue.state() : "open");
            ps.setString(8, authorLogin);
            ps.setArray(9, assigneeArray);
            ps.setArray(10, labelArray);
            ps.setTimestamp(11, ts(createdAt));
            ps.setTimestamp(12, ts(updatedAt));
            ps.setTimestamp(13, ts(issue.closedAt()));
            return ps;
        });
    }

    private static String normalizeReviewState(String state) {
        if (state == null) {
            return "COMMENTED";
        }
        String upper = state.toUpperCase();
        return switch (upper) {
            case "APPROVED", "CHANGES_REQUESTED", "COMMENTED", "DISMISSED" -> upper;
            default -> "COMMENTED";
        };
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }

    private static Timestamp ts(Instant instant) {
        return instant != null ? Timestamp.from(instant) : null;
    }
}
