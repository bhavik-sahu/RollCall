package com.rollcall.ingest;

import com.rollcall.github.GitHubClient;
import com.rollcall.github.GitHubDiagnosticsEvaluator;
import com.rollcall.github.GitHubInstallation;
import com.rollcall.github.GitHubInstallationRepository;
import com.rollcall.ingest.BackfillService.BackfillJobResponse;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IngestStatusService {

    private final JdbcTemplate jdbcTemplate;
    private final BackfillService backfillService;
    private final GitHubInstallationRepository installationRepository;
    private final GitHubClient gitHubClient;
    private final Clock clock;

    public IngestStatusService(
            JdbcTemplate jdbcTemplate,
            BackfillService backfillService,
            GitHubInstallationRepository installationRepository,
            GitHubClient gitHubClient,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.backfillService = backfillService;
        this.installationRepository = installationRepository;
        this.gitHubClient = gitHubClient;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public IngestStatusResponse getStatus(UUID workspaceId) {
        Map<String, Long> webhookCounts = new LinkedHashMap<>();
        jdbcTemplate.query("""
                SELECT status, COUNT(*) AS cnt
                FROM webhook_event
                WHERE workspace_id = ?
                GROUP BY status
                """,
                rs -> {
                    webhookCounts.put(rs.getString("status"), rs.getLong("cnt"));
                },
                workspaceId
        );

        Timestamp lastReceivedTs = jdbcTemplate.queryForObject(
                "SELECT MAX(received_at) FROM webhook_event WHERE workspace_id = ?",
                Timestamp.class,
                workspaceId
        );
        Instant lastEventReceivedAt = lastReceivedTs != null ? lastReceivedTs.toInstant() : null;

        List<RepoIngestCounts> repoCounts = jdbcTemplate.query("""
                SELECT
                    r.github_repo_id,
                    r.full_name,
                    (SELECT COUNT(*) FROM pull_request p WHERE p.workspace_id = r.workspace_id AND p.repo_id = r.id) AS pr_count,
                    (SELECT COUNT(*) FROM commit c WHERE c.workspace_id = r.workspace_id AND c.repo_id = r.id) AS commit_count,
                    (SELECT COUNT(*) FROM pr_review pr
                        JOIN pull_request p ON p.id = pr.pull_request_id
                        WHERE pr.workspace_id = r.workspace_id AND p.repo_id = r.id) AS review_count,
                    (SELECT COUNT(*) FROM check_run cr WHERE cr.workspace_id = r.workspace_id AND cr.repo_id = r.id) AS check_run_count,
                    (SELECT COUNT(*) FROM issue i WHERE i.workspace_id = r.workspace_id AND i.repo_id = r.id) AS issue_count
                FROM github_repo r
                WHERE r.workspace_id = ? AND r.tracked = true
                ORDER BY r.full_name ASC
                """,
                (rs, rowNum) -> new RepoIngestCounts(
                        rs.getLong("github_repo_id"),
                        rs.getString("full_name"),
                        rs.getLong("pr_count"),
                        rs.getLong("commit_count"),
                        rs.getLong("review_count"),
                        rs.getLong("check_run_count"),
                        rs.getLong("issue_count")
                ),
                workspaceId
        );

        BackfillJobResponse latestJob = null;
        try {
            latestJob = backfillService.getLatestBackfill(workspaceId);
        } catch (Exception ignored) {
            // No backfill job yet
        }

        List<String> warnings = computeWarnings(workspaceId, lastEventReceivedAt, latestJob);

        return new IngestStatusResponse(webhookCounts, lastEventReceivedAt, repoCounts, latestJob, warnings);
    }

    private List<String> computeWarnings(
            UUID workspaceId,
            Instant lastEventReceivedAt,
            BackfillJobResponse latestJob
    ) {
        List<String> warnings = new ArrayList<>();
        GitHubInstallation installation = installationRepository.findByWorkspaceId(workspaceId).orElse(null);
        if (installation != null) {
            gitHubClient.getInstallationDiagnostics(installation.getInstallationId()).ifPresent(diag -> {
                if (!GitHubDiagnosticsEvaluator.computeMissingPermissions(diag.permissions()).isEmpty()) {
                    warnings.add("MISSING_PERMISSIONS");
                }
                if (!GitHubDiagnosticsEvaluator.computeMissingEvents(diag.events()).isEmpty()) {
                    warnings.add("MISSING_EVENTS");
                }
            });
            Instant threshold = clock.instant().minus(Duration.ofMinutes(10));
            if (lastEventReceivedAt == null && installation.getCreatedAt().isBefore(threshold)) {
                warnings.add("NO_WEBHOOK_EVENTS_RECEIVED");
            }
        }
        if (latestJob != null && latestJob.counts() != null) {
            Object repoErrors = latestJob.counts().get("repoErrors");
            if (repoErrors instanceof Collection<?> col && !col.isEmpty()) {
                warnings.add("BACKFILL_REPO_ERRORS");
            }
        }
        return warnings;
    }

    public record RepoIngestCounts(
            long githubRepoId,
            String fullName,
            long pullRequests,
            long commits,
            long reviews,
            long checkRuns,
            long issues
    ) {
    }

    public record IngestStatusResponse(
            Map<String, Long> webhookEventsByStatus,
            Instant lastEventReceivedAt,
            List<RepoIngestCounts> trackedRepos,
            BackfillJobResponse latestBackfillJob,
            List<String> warnings
    ) {
    }
}
