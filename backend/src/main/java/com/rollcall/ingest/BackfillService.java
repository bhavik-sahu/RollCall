package com.rollcall.ingest;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollcall.common.ConflictException;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.github.GitHubClient;
import com.rollcall.github.GitHubClient.GitHubCheckRunInfo;
import com.rollcall.github.GitHubClient.GitHubCommitInfo;
import com.rollcall.github.GitHubClient.GitHubIssueInfo;
import com.rollcall.github.GitHubClient.GitHubPullRequestInfo;
import com.rollcall.github.GitHubClient.GitHubReviewInfo;
import com.rollcall.github.GitHubInstallation;
import com.rollcall.github.GitHubInstallationRepository;
import com.rollcall.github.GitHubInstallationUnavailableException;
import com.rollcall.github.GitHubRateLimitException;
import com.rollcall.github.GitHubRepo;
import com.rollcall.github.GitHubRepoAccessException;
import com.rollcall.github.GitHubRepoRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BackfillService {

    private static final Logger log = LoggerFactory.getLogger(BackfillService.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final IngestProperties properties;
    private final IngestFilters filters;
    private final IngestUpsertService upsertService;
    private final GitHubInstallationRepository installationRepository;
    private final GitHubRepoRepository repoRepository;
    private final GitHubClient gitHubClient;
    private final ObjectProvider<BackfillService> selfProvider;
    private final Clock clock;

    public BackfillService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            IngestProperties properties,
            IngestFilters filters,
            IngestUpsertService upsertService,
            GitHubInstallationRepository installationRepository,
            GitHubRepoRepository repoRepository,
            GitHubClient gitHubClient,
            ObjectProvider<BackfillService> selfProvider,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.filters = filters;
        this.upsertService = upsertService;
        this.installationRepository = installationRepository;
        this.repoRepository = repoRepository;
        this.gitHubClient = gitHubClient;
        this.selfProvider = selfProvider;
        this.clock = clock;
    }

    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public BackfillJobResponse startBackfill(UUID workspaceId) {
        if (!installationRepository.existsByWorkspaceId(workspaceId)) {
            throw new ResourceNotFoundException("GitHub installation not found");
        }
        BackfillJobResponse created = insertRunningJobOrThrow(workspaceId);
        selfProvider.getObject().runBackfillAsync(created.id(), workspaceId);
        return created;
    }

    public void startBackfillIfNoneRunning(UUID workspaceId) {
        if (!installationRepository.existsByWorkspaceId(workspaceId)) {
            return;
        }
        try {
            BackfillJobResponse created = insertRunningJobOrThrow(workspaceId);
            selfProvider.getObject().runBackfillAsync(created.id(), workspaceId);
        } catch (ConflictException ignored) {
            // A backfill job is already running for this workspace.
        }
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public BackfillJobResponse getLatestBackfill(UUID workspaceId) {
        List<BackfillJobResponse> rows = jdbcTemplate.query("""
                SELECT id, workspace_id, status, started_at, finished_at, counts::text AS counts_json, error_code
                FROM backfill_job
                WHERE workspace_id = ?
                ORDER BY started_at DESC
                LIMIT 1
                """,
                (rs, rowNum) -> new BackfillJobResponse(
                        rs.getObject("id", UUID.class),
                        rs.getObject("workspace_id", UUID.class),
                        rs.getString("status"),
                        rs.getTimestamp("started_at").toInstant(),
                        rs.getTimestamp("finished_at") != null ? rs.getTimestamp("finished_at").toInstant() : null,
                        parseCounts(rs.getString("counts_json")),
                        rs.getString("error_code")
                ),
                workspaceId
        );
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("No backfill job found for this workspace");
        }
        return rows.get(0);
    }

    @Async("backfillExecutor")
    public void runBackfillAsync(UUID jobId, UUID workspaceId) {
        executeBackfillJob(jobId, workspaceId);
    }

    public void executeBackfillJob(UUID jobId, UUID workspaceId) {
        int windowDays = properties.backfillDays();
        Instant cutoff = clock.instant().minus(Duration.ofDays(windowDays));
        gitHubClient.beginApiCallCount();
        try {
            GitHubInstallation installation = installationRepository.findByWorkspaceId(workspaceId)
                    .orElseThrow(() -> new ResourceNotFoundException("GitHub installation not found"));
            List<GitHubRepo> trackedRepos = repoRepository.findAllByWorkspaceIdAndTrackedTrueOrderByFullNameAsc(workspaceId);

            SyncResult result = syncTrackedRepos(
                    workspaceId,
                    installation.getInstallationId(),
                    trackedRepos,
                    cutoff,
                    properties.backfillMaxPrsPerRepo()
            );

            int apiCalls = gitHubClient.currentApiCallCount();
            String finalStatus = (result.rateLimitStopped() || !result.repoErrors().isEmpty())
                    ? "PARTIAL"
                    : "COMPLETED";
            finishJob(jobId, finalStatus, result.toCountsMap(windowDays, cutoff, apiCalls), null);
        } catch (GitHubRateLimitException ex) {
            int apiCalls = gitHubClient.currentApiCallCount();
            Map<String, Object> counts = new LinkedHashMap<>();
            counts.put("rateLimitStopped", true);
            counts.put("windowDays", windowDays);
            counts.put("windowStart", cutoff.toString());
            counts.put("apiCalls", apiCalls);
            finishJob(jobId, "PARTIAL", counts, GitHubRateLimitException.CODE);
        } catch (GitHubInstallationUnavailableException ex) {
            int apiCalls = gitHubClient.currentApiCallCount();
            Map<String, Object> counts = new LinkedHashMap<>();
            counts.put("windowDays", windowDays);
            counts.put("windowStart", cutoff.toString());
            counts.put("apiCalls", apiCalls);
            finishJob(jobId, "FAILED", counts, GitHubInstallationUnavailableException.CODE);
        } catch (Exception ex) {
            log.warn("Backfill job failed: {}", ex.getClass().getSimpleName());
            finishJob(jobId, "FAILED", Map.of(), ex.getClass().getSimpleName());
        } finally {
            gitHubClient.endApiCallCount();
        }
    }

    public SyncResult syncTrackedRepos(
            UUID workspaceId,
            long installationId,
            List<GitHubRepo> trackedRepos,
            Instant cutoff,
            int maxPrsPerRepo
    ) {
        int prs = 0;
        int reviews = 0;
        int commits = 0;
        int issues = 0;
        int checkRuns = 0;
        int reposProcessed = 0;
        boolean rateLimitStopped = false;
        List<RepoError> repoErrors = new ArrayList<>();

        for (GitHubRepo repo : trackedRepos) {
            if (isRateLimitLow(installationId)) {
                rateLimitStopped = true;
                break;
            }

            try {
                List<GitHubPullRequestInfo> repoPrs = gitHubClient.listPullRequests(
                        installationId,
                        repo.getFullName(),
                        cutoff,
                        maxPrsPerRepo
                );

                for (GitHubPullRequestInfo summary : repoPrs) {
                    if (isRateLimitLow(installationId)) {
                        rateLimitStopped = true;
                        break;
                    }
                    if (summary.author() != null && filters.isBotAuthor(summary.author().type(), summary.author().login())) {
                        continue;
                    }

                    GitHubPullRequestInfo detailed = gitHubClient.getPullRequest(
                            installationId,
                            repo.getFullName(),
                            summary.number()
                    );
                    UUID prId = upsertService.upsertPullRequest(workspaceId, repo.getId(), detailed);
                    prs++;

                    List<GitHubReviewInfo> prReviews = gitHubClient.listPullRequestReviews(
                            installationId,
                            repo.getFullName(),
                            summary.number()
                    );
                    for (GitHubReviewInfo rev : prReviews) {
                        if (rev.reviewer() != null && filters.isBotAuthor(rev.reviewer().type(), rev.reviewer().login())) {
                            continue;
                        }
                        upsertService.upsertPrReview(workspaceId, prId, rev);
                        reviews++;
                    }

                    if ("open".equalsIgnoreCase(detailed.state()) && detailed.headSha() != null && !detailed.headSha().isBlank()) {
                        if (isRateLimitLow(installationId)) {
                            rateLimitStopped = true;
                            break;
                        }
                        List<GitHubCheckRunInfo> runs = gitHubClient.listCheckRunsForRef(
                                installationId,
                                repo.getFullName(),
                                detailed.headSha()
                        );
                        for (GitHubCheckRunInfo cr : runs) {
                            upsertService.upsertCheckRun(workspaceId, repo.getId(), cr);
                            checkRuns++;
                        }
                    }
                }

                if (rateLimitStopped) {
                    break;
                }

                List<GitHubCommitInfo> repoCommits = gitHubClient.listCommits(
                        installationId,
                        repo.getFullName(),
                        cutoff,
                        maxPrsPerRepo
                );
                int detailCalls = 0;
                for (GitHubCommitInfo c : repoCommits) {
                    if (filters.isMergeCommit(c.parentCount())) {
                        continue;
                    }
                    if (c.author() != null && filters.isBotAuthor(c.author().type(), c.author().login())) {
                        continue;
                    }
                    if (detailCalls < properties.backfillMaxCommitDetailCallsPerRepo()) {
                        if (isRateLimitLow(installationId)) {
                            rateLimitStopped = true;
                            break;
                        }
                        List<String> filePaths = gitHubClient.getCommitFilePaths(
                                installationId,
                                repo.getFullName(),
                                c.sha()
                        );
                        detailCalls++;
                        if (filters.isOnlyIgnoredFiles(filePaths)) {
                            continue;
                        }
                    }
                    UUID linkedPrId = upsertService.findPullRequestIdByHeadSha(workspaceId, repo.getId(), c.sha()).orElse(null);
                    upsertService.upsertCommit(workspaceId, repo.getId(), c, linkedPrId, repo.getDefaultBranch());
                    commits++;
                }

                if (rateLimitStopped) {
                    break;
                }

                if (isRateLimitLow(installationId)) {
                    rateLimitStopped = true;
                    break;
                }

                List<GitHubIssueInfo> repoIssues = gitHubClient.listIssues(
                        installationId,
                        repo.getFullName(),
                        cutoff,
                        maxPrsPerRepo
                );
                for (GitHubIssueInfo issue : repoIssues) {
                    if (issue.isPullRequest()) {
                        continue;
                    }
                    if (issue.author() != null && filters.isBotAuthor(issue.author().type(), issue.author().login())) {
                        continue;
                    }
                    upsertService.upsertIssue(workspaceId, repo.getId(), issue);
                    issues++;
                }

                reposProcessed++;
            } catch (GitHubRepoAccessException ex) {
                repoErrors.add(new RepoError(repo.getFullName(), ex.getCode()));
            }
        }

        return new SyncResult(prs, reviews, commits, issues, checkRuns, reposProcessed, rateLimitStopped, repoErrors);
    }

    private boolean isRateLimitLow(long installationId) {
        OptionalInt remaining = gitHubClient.getLastRateLimitRemaining(installationId);
        return remaining.isPresent() && remaining.getAsInt() < properties.backfillMinRateLimitRemaining();
    }

    private BackfillJobResponse insertRunningJobOrThrow(UUID workspaceId) {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        try {
            jdbcTemplate.update("""
                    INSERT INTO backfill_job (id, workspace_id, status, started_at, counts)
                    VALUES (?, ?, 'RUNNING', ?, '{}'::jsonb)
                    """,
                    id, workspaceId, Timestamp.from(now)
            );
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("A backfill job is already running for this workspace");
        }
        return new BackfillJobResponse(id, workspaceId, "RUNNING", now, null, Map.of(), null);
    }

    private void finishJob(UUID jobId, String status, Map<String, Object> counts, String errorCode) {
        String countsJson;
        try {
            countsJson = objectMapper.writeValueAsString(counts);
        } catch (JsonProcessingException e) {
            countsJson = "{}";
        }
        jdbcTemplate.update("""
                UPDATE backfill_job
                SET status = ?, finished_at = ?, counts = ?::jsonb, error_code = ?
                WHERE id = ?
                """,
                status,
                Timestamp.from(clock.instant()),
                countsJson,
                errorCode,
                jobId
        );
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseCounts(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    public record BackfillJobResponse(
            UUID id,
            UUID workspaceId,
            String status,
            Instant startedAt,
            Instant finishedAt,
            Map<String, Object> counts,
            String errorCode
    ) {
    }

    public record RepoError(String repo, String code) {
    }

    public record SyncResult(
            int prs,
            int reviews,
            int commits,
            int issues,
            int checkRuns,
            int reposProcessed,
            boolean rateLimitStopped,
            List<RepoError> repoErrors
    ) {
        Map<String, Object> toCountsMap(int windowDays, Instant windowStart, int apiCalls) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("prs", prs);
            map.put("reviews", reviews);
            map.put("commits", commits);
            map.put("issues", issues);
            map.put("checkRuns", checkRuns);
            map.put("reposProcessed", reposProcessed);
            map.put("rateLimitStopped", rateLimitStopped);
            map.put("windowDays", windowDays);
            map.put("windowStart", windowStart.toString());
            map.put("apiCalls", apiCalls);
            map.put("repoErrors", repoErrors.stream()
                    .map(e -> Map.of("repo", e.repo(), "code", e.code()))
                    .toList());
            return map;
        }
    }
}
