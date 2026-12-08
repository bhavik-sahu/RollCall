package com.rollcall.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollcall.github.GitHubClient.GitHubCheckRunInfo;
import com.rollcall.github.GitHubClient.GitHubCommitInfo;
import com.rollcall.github.GitHubClient.GitHubIssueInfo;
import com.rollcall.github.GitHubClient.GitHubPullRequestInfo;
import com.rollcall.github.GitHubClient.GitHubReviewInfo;
import com.rollcall.github.GitHubClient.GitHubUserRef;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WebhookProcessingService {

    private static final Logger log = LoggerFactory.getLogger(WebhookProcessingService.class);
    private static final Set<String> HANDLED_PR_ACTIONS = Set.of(
            "opened", "edited", "closed", "reopened", "synchronize", "ready_for_review", "converted_to_draft"
    );
    private static final Set<String> HANDLED_REVIEW_ACTIONS = Set.of("submitted", "edited", "dismissed");

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final IngestProperties properties;
    private final IngestFilters filters;
    private final IngestUpsertService upsertService;
    private final TransactionTemplate transactionTemplate;

    public WebhookProcessingService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            IngestProperties properties,
            IngestFilters filters,
            IngestUpsertService upsertService,
            TransactionTemplate transactionTemplate
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.filters = filters;
        this.upsertService = upsertService;
        this.transactionTemplate = transactionTemplate;
    }

    @Async("webhookExecutor")
    public void processEventAsync(UUID eventId) {
        processSingleEvent(eventId);
    }

    /**
     * Safety-net sweep (default every 30 minutes) for stale RECEIVED (> 1 min), retryable FAILED,
     * and expired PROCESSING lease rows. Infrequent so Neon serverless compute can suspend when idle.
     */
    @Scheduled(
            fixedDelayString = "#{${ingest.sweep-interval-minutes:30} * 60000}",
            initialDelayString = "#{${ingest.sweep-interval-minutes:30} * 60000}"
    )
    public void sweepPendingEvents() {
        Instant now = Instant.now();
        Instant staleCutoff = now.minusSeconds(60);

        // 1a) Reclaim expired PROCESSING rows under attempt cap -> RECEIVED
        jdbcTemplate.update("""
                UPDATE webhook_event
                SET status = 'RECEIVED', attempts = attempts + 1, next_attempt_at = ?
                WHERE status = 'PROCESSING'
                  AND next_attempt_at <= ?
                  AND attempts + 1 < ?
                """,
                Timestamp.from(now),
                Timestamp.from(now),
                properties.maxAttempts()
        );

        // 1b) Mark expired PROCESSING rows at attempt cap -> FAILED with STUCK_PROCESSING
        jdbcTemplate.update("""
                UPDATE webhook_event
                SET status = 'FAILED', attempts = attempts + 1, last_error = 'STUCK_PROCESSING'
                WHERE status = 'PROCESSING'
                  AND next_attempt_at <= ?
                  AND attempts + 1 >= ?
                """,
                Timestamp.from(now),
                properties.maxAttempts()
        );

        List<UUID> candidateIds = jdbcTemplate.query("""
                SELECT id
                FROM webhook_event
                WHERE (status = 'RECEIVED' AND received_at <= ?)
                   OR (status = 'FAILED' AND attempts < ? AND next_attempt_at <= ?)
                ORDER BY received_at ASC
                LIMIT 50
                """,
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                Timestamp.from(staleCutoff),
                properties.maxAttempts(),
                Timestamp.from(now)
        );

        for (UUID id : candidateIds) {
            processSingleEvent(id);
        }
    }

    public void processSingleEvent(UUID eventId) {
        ClaimedEvent claimed = claimEvent(eventId);
        if (claimed == null) {
            return;
        }

        try {
            String outcome = transactionTemplate.execute(status -> handleClaimedEvent(claimed));
            markCompleted(claimed.id(), outcome != null ? outcome : "PROCESSED");
        } catch (Exception ex) {
            log.warn("Webhook event processing failed: eventType={}, error={}",
                    claimed.eventType(), ex.getClass().getSimpleName());
            markFailedOrRetry(claimed.id(), claimed.attempts(), ex.getClass().getSimpleName());
        }
    }

    private ClaimedEvent claimEvent(UUID eventId) {
        return transactionTemplate.execute(status -> {
            List<ClaimedEvent> rows = jdbcTemplate.query("""
                    SELECT id, workspace_id, event_type, action, installation_id, payload::text AS payload_text, attempts
                    FROM webhook_event
                    WHERE id = ?
                      AND status IN ('RECEIVED', 'FAILED')
                      AND attempts < ?
                    FOR UPDATE SKIP LOCKED
                    """,
                    (rs, rowNum) -> new ClaimedEvent(
                            rs.getObject("id", UUID.class),
                            rs.getObject("workspace_id", UUID.class),
                            rs.getString("event_type"),
                            rs.getString("action"),
                            (Long) rs.getObject("installation_id"),
                            rs.getString("payload_text"),
                            rs.getInt("attempts") + 1
                    ),
                    eventId,
                    properties.maxAttempts()
            );
            if (rows.isEmpty()) {
                return null;
            }
            ClaimedEvent ev = rows.get(0);
            Instant leaseUntil = Instant.now().plusSeconds(600);
            jdbcTemplate.update(
                    "UPDATE webhook_event SET status = 'PROCESSING', attempts = ?, next_attempt_at = ? WHERE id = ?",
                    ev.attempts(),
                    Timestamp.from(leaseUntil),
                    ev.id()
            );
            return ev;
        });
    }

    private void markCompleted(UUID eventId, String finalStatus) {
        jdbcTemplate.update(
                "UPDATE webhook_event SET status = ?, last_error = NULL, processed_at = ? WHERE id = ?",
                finalStatus,
                Timestamp.from(Instant.now()),
                eventId
        );
    }

    private void markFailedOrRetry(UUID eventId, int attempts, String errorCode) {
        String shortCode = errorCode != null && errorCode.length() > 64
                ? errorCode.substring(0, 64)
                : errorCode;
        long delaySeconds = properties.backoffBaseSeconds() * (1L << Math.min(attempts - 1, 10));
        Instant nextAttempt = Instant.now().plusSeconds(delaySeconds);

        jdbcTemplate.update(
                "UPDATE webhook_event SET status = 'FAILED', last_error = ?, next_attempt_at = ? WHERE id = ?",
                shortCode,
                Timestamp.from(nextAttempt),
                eventId
        );
    }

    private String handleClaimedEvent(ClaimedEvent ev) {
        if (ev.payloadText() == null || ev.workspaceId() == null) {
            return "IGNORED";
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(ev.payloadText());
        } catch (Exception ex) {
            throw new IllegalArgumentException("INVALID_JSON");
        }

        return switch (ev.eventType()) {
            case "installation" -> handleInstallationEvent(ev.workspaceId(), ev.action(), ev.installationId());
            case "installation_repositories" -> handleInstallationReposEvent(ev.workspaceId(), ev.action(), root);
            case "pull_request" -> handlePullRequestEvent(ev.workspaceId(), ev.action(), root);
            case "pull_request_review" -> handlePullRequestReviewEvent(ev.workspaceId(), ev.action(), root);
            case "push" -> handlePushEvent(ev.workspaceId(), root);
            case "check_run" -> handleCheckRunEvent(ev.workspaceId(), root);
            case "issues" -> handleIssuesEvent(ev.workspaceId(), root);
            default -> "IGNORED";
        };
    }

    private String handleInstallationEvent(UUID workspaceId, String action, Long installationId) {
        if (installationId == null || action == null) {
            return "IGNORED";
        }
        Instant now = Instant.now();
        return switch (action) {
            case "deleted" -> {
                jdbcTemplate.update(
                        "UPDATE github_installation SET status = 'ERROR', last_error = 'UNINSTALLED', updated_at = ? WHERE workspace_id = ? AND installation_id = ?",
                        Timestamp.from(now), workspaceId, installationId
                );
                yield "PROCESSED";
            }
            case "suspend" -> {
                jdbcTemplate.update(
                        "UPDATE github_installation SET status = 'ERROR', last_error = 'SUSPENDED', updated_at = ? WHERE workspace_id = ? AND installation_id = ?",
                        Timestamp.from(now), workspaceId, installationId
                );
                yield "PROCESSED";
            }
            case "unsuspend" -> {
                jdbcTemplate.update(
                        "UPDATE github_installation SET status = 'ACTIVE', last_error = NULL, updated_at = ? WHERE workspace_id = ? AND installation_id = ?",
                        Timestamp.from(now), workspaceId, installationId
                );
                yield "PROCESSED";
            }
            default -> "IGNORED";
        };
    }

    private String handleInstallationReposEvent(UUID workspaceId, String action, JsonNode root) {
        List<UUID> installationIds = jdbcTemplate.query(
                "SELECT id FROM github_installation WHERE workspace_id = ?",
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                workspaceId
        );
        if (installationIds.isEmpty()) {
            return "IGNORED";
        }
        UUID installationRowId = installationIds.get(0);
        Instant now = Instant.now();

        if ("removed".equals(action) && root.has("repositories_removed")) {
            for (JsonNode repoNode : root.get("repositories_removed")) {
                long githubRepoId = repoNode.path("id").asLong();
                jdbcTemplate.update(
                        "UPDATE github_repo SET tracked = false, updated_at = ? WHERE workspace_id = ? AND github_repo_id = ?",
                        Timestamp.from(now), workspaceId, githubRepoId
                );
            }
            return "PROCESSED";
        }

        if ("added".equals(action) && root.has("repositories_added")) {
            for (JsonNode repoNode : root.get("repositories_added")) {
                long githubRepoId = repoNode.path("id").asLong();
                String fullName = repoNode.path("full_name").asText("");
                boolean isPrivate = repoNode.path("private").asBoolean(false);
                // Never auto-track newly added repositories
                jdbcTemplate.update("""
                        INSERT INTO github_repo (
                            id, workspace_id, installation_id, github_repo_id, full_name,
                            private, default_branch, tracked, created_at, updated_at
                        )
                        VALUES (?, ?, ?, ?, ?, ?, 'main', false, ?, ?)
                        ON CONFLICT (workspace_id, github_repo_id) DO NOTHING
                        """,
                        UUID.randomUUID(), workspaceId, installationRowId, githubRepoId,
                        fullName, isPrivate, Timestamp.from(now), Timestamp.from(now)
                );
            }
            return "PROCESSED";
        }
        return "IGNORED";
    }

    private String handlePullRequestEvent(UUID workspaceId, String action, JsonNode root) {
        if (action == null || !HANDLED_PR_ACTIONS.contains(action)) {
            return "IGNORED";
        }
        UUID repoId = resolveTrackedRepoId(workspaceId, root);
        if (repoId == null) {
            return "IGNORED";
        }
        JsonNode prNode = root.get("pull_request");
        if (prNode == null || prNode.isNull()) {
            return "IGNORED";
        }

        GitHubUserRef author = parseUser(prNode.get("user"));
        if (author != null && filters.isBotAuthor(author.type(), author.login())) {
            return "IGNORED";
        }

        GitHubPullRequestInfo prInfo = parsePullRequest(prNode, author);
        upsertService.upsertPullRequest(workspaceId, repoId, prInfo);
        return "PROCESSED";
    }

    private String handlePullRequestReviewEvent(UUID workspaceId, String action, JsonNode root) {
        if (action == null || !HANDLED_REVIEW_ACTIONS.contains(action)) {
            return "IGNORED";
        }
        UUID repoId = resolveTrackedRepoId(workspaceId, root);
        if (repoId == null) {
            return "IGNORED";
        }
        JsonNode reviewNode = root.get("review");
        JsonNode prNode = root.get("pull_request");
        if (reviewNode == null || prNode == null) {
            return "IGNORED";
        }

        GitHubUserRef reviewer = parseUser(reviewNode.get("user"));
        if (reviewer != null && filters.isBotAuthor(reviewer.type(), reviewer.login())) {
            return "IGNORED";
        }

        long githubPrId = prNode.path("id").asLong();
        Optional<UUID> prIdOpt = upsertService.findPullRequestIdByGithubPrId(workspaceId, repoId, githubPrId);
        UUID prId = prIdOpt.orElseGet(() -> {
            GitHubUserRef prAuthor = parseUser(prNode.get("user"));
            return upsertService.upsertPullRequest(workspaceId, repoId, parsePullRequest(prNode, prAuthor));
        });

        GitHubReviewInfo reviewInfo = new GitHubReviewInfo(
                reviewNode.path("id").asLong(),
                reviewer,
                reviewNode.path("state").asText("COMMENTED"),
                parseInstant(reviewNode.path("submitted_at").asText(null))
        );
        upsertService.upsertPrReview(workspaceId, prId, reviewInfo);
        return "PROCESSED";
    }

    private String handlePushEvent(UUID workspaceId, JsonNode root) {
        UUID repoId = resolveTrackedRepoId(workspaceId, root);
        if (repoId == null) {
            return "IGNORED";
        }
        String ref = root.path("ref").asText("");
        String branch = ref.startsWith("refs/heads/") ? ref.substring("refs/heads/".length()) : null;

        JsonNode senderNode = root.get("sender");
        GitHubUserRef sender = parseUser(senderNode);

        JsonNode commitsNode = root.get("commits");
        if (commitsNode == null || !commitsNode.isArray()) {
            return "PROCESSED";
        }

        for (JsonNode c : commitsNode) {
            String sha = c.path("id").asText(null);
            if (sha == null || sha.isBlank()) {
                continue;
            }
            int parentCount = c.has("parents") && c.get("parents").isArray() ? c.get("parents").size() : 1;
            if (filters.isMergeCommit(parentCount)) {
                continue;
            }

            JsonNode authorNode = c.get("author");
            String authorLogin = authorNode != null ? textOrNull(authorNode.get("username")) : null;
            if (authorLogin == null && sender != null) {
                authorLogin = sender.login();
            }
            String authorType = sender != null ? sender.type() : null;
            if (filters.isBotAuthor(authorType, authorLogin)) {
                continue;
            }

            List<String> filePaths = new ArrayList<>();
            collectArrayTexts(c.get("added"), filePaths);
            collectArrayTexts(c.get("modified"), filePaths);
            collectArrayTexts(c.get("removed"), filePaths);
            if (filters.isOnlyIgnoredFiles(filePaths)) {
                continue;
            }

            String authorName = authorNode != null ? textOrNull(authorNode.get("name")) : null;
            String message = c.path("message").asText("");
            Instant committedAt = parseInstant(c.path("timestamp").asText(null));
            GitHubUserRef commitAuthorRef = new GitHubUserRef(
                    sender != null && sender.login() != null && sender.login().equals(authorLogin) ? sender.id() : null,
                    authorLogin,
                    authorType
            );
            UUID linkedPrId = upsertService.findPullRequestIdByHeadSha(workspaceId, repoId, sha).orElse(null);

            upsertService.upsertCommit(
                    workspaceId,
                    repoId,
                    new GitHubCommitInfo(sha, commitAuthorRef, authorName, message, committedAt, parentCount, filePaths),
                    linkedPrId,
                    branch
            );
        }
        return "PROCESSED";
    }

    private String handleCheckRunEvent(UUID workspaceId, JsonNode root) {
        UUID repoId = resolveTrackedRepoId(workspaceId, root);
        if (repoId == null) {
            return "IGNORED";
        }
        JsonNode crNode = root.get("check_run");
        if (crNode == null || crNode.isNull()) {
            return "IGNORED";
        }
        GitHubCheckRunInfo info = new GitHubCheckRunInfo(
                crNode.path("id").asLong(),
                crNode.path("head_sha").asText(""),
                crNode.path("name").asText("check"),
                crNode.path("status").asText("queued"),
                textOrNull(crNode.get("conclusion")),
                parseInstant(textOrNull(crNode.get("completed_at"))),
                parseInstant(textOrNull(crNode.get("started_at")))
        );
        upsertService.upsertCheckRun(workspaceId, repoId, info);
        return "PROCESSED";
    }

    private String handleIssuesEvent(UUID workspaceId, JsonNode root) {
        UUID repoId = resolveTrackedRepoId(workspaceId, root);
        if (repoId == null) {
            return "IGNORED";
        }
        JsonNode issueNode = root.get("issue");
        if (issueNode == null || issueNode.isNull() || issueNode.hasNonNull("pull_request")) {
            return "IGNORED";
        }
        GitHubUserRef author = parseUser(issueNode.get("user"));
        if (author != null && filters.isBotAuthor(author.type(), author.login())) {
            return "IGNORED";
        }

        List<String> assignees = new ArrayList<>();
        if (issueNode.has("assignees") && issueNode.get("assignees").isArray()) {
            for (JsonNode a : issueNode.get("assignees")) {
                String login = textOrNull(a.get("login"));
                if (login != null) assignees.add(login);
            }
        }
        List<String> labels = new ArrayList<>();
        if (issueNode.has("labels") && issueNode.get("labels").isArray()) {
            for (JsonNode l : issueNode.get("labels")) {
                String name = textOrNull(l.get("name"));
                if (name != null) labels.add(name);
            }
        }

        GitHubIssueInfo info = new GitHubIssueInfo(
                issueNode.path("id").asLong(),
                issueNode.path("number").asInt(),
                issueNode.path("title").asText(""),
                issueNode.path("state").asText("open"),
                author,
                assignees,
                labels,
                parseInstant(textOrNull(issueNode.get("created_at"))),
                parseInstant(textOrNull(issueNode.get("updated_at"))),
                parseInstant(textOrNull(issueNode.get("closed_at"))),
                false
        );
        upsertService.upsertIssue(workspaceId, repoId, info);
        return "PROCESSED";
    }

    private UUID resolveTrackedRepoId(UUID workspaceId, JsonNode root) {
        long githubRepoId = root.path("repository").path("id").asLong(-1L);
        if (githubRepoId <= 0) {
            return null;
        }
        List<UUID> ids = jdbcTemplate.query(
                "SELECT id FROM github_repo WHERE workspace_id = ? AND github_repo_id = ? AND tracked = true",
                (rs, rowNum) -> rs.getObject("id", UUID.class),
                workspaceId,
                githubRepoId
        );
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static GitHubPullRequestInfo parsePullRequest(JsonNode prNode, GitHubUserRef author) {
        Instant mergedAt = parseInstant(textOrNull(prNode.get("merged_at")));
        boolean mergedFlag = prNode.path("merged").asBoolean(false);
        String state = (mergedAt != null || mergedFlag) ? "merged" : prNode.path("state").asText("open");
        String mergedBy = prNode.hasNonNull("merged_by") ? textOrNull(prNode.get("merged_by").get("login")) : null;

        return new GitHubPullRequestInfo(
                prNode.path("id").asLong(),
                prNode.path("number").asInt(),
                prNode.path("title").asText(""),
                state,
                prNode.path("draft").asBoolean(false),
                author,
                prNode.path("base").path("ref").asText(""),
                prNode.path("head").path("ref").asText(""),
                prNode.path("head").path("sha").asText(""),
                prNode.path("additions").asInt(0),
                prNode.path("deletions").asInt(0),
                prNode.path("changed_files").asInt(0),
                parseInstant(textOrNull(prNode.get("created_at"))),
                parseInstant(textOrNull(prNode.get("updated_at"))),
                parseInstant(textOrNull(prNode.get("closed_at"))),
                mergedAt,
                mergedBy
        );
    }

    private static GitHubUserRef parseUser(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        Long id = node.hasNonNull("id") ? node.get("id").asLong() : null;
        return new GitHubUserRef(id, textOrNull(node.get("login")), textOrNull(node.get("type")));
    }

    private static void collectArrayTexts(JsonNode arr, List<String> dest) {
        if (arr != null && arr.isArray()) {
            for (JsonNode n : arr) {
                if (n.isTextual()) {
                    dest.add(n.asText());
                }
            }
        }
    }

    private static String textOrNull(JsonNode node) {
        return node != null && !node.isNull() ? node.asText() : null;
    }

    private static Instant parseInstant(String iso) {
        return (iso != null && !iso.isBlank()) ? Instant.parse(iso) : null;
    }

    private record ClaimedEvent(
            UUID id,
            UUID workspaceId,
            String eventType,
            String action,
            Long installationId,
            String payloadText,
            int attempts
    ) {
    }
}
