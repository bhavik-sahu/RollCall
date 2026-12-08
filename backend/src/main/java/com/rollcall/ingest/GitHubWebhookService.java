package com.rollcall.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class GitHubWebhookService {

    private static final Logger log = LoggerFactory.getLogger(GitHubWebhookService.class);
    private static final Set<String> REPO_SCOPED_EVENTS = Set.of(
            "pull_request",
            "pull_request_review",
            "push",
            "check_run",
            "issues"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final WebhookProcessingService processingService;

    public GitHubWebhookService(
            JdbcTemplate jdbcTemplate,
            ObjectMapper objectMapper,
            WebhookProcessingService processingService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.processingService = processingService;
    }

    public ReceiveResult receiveWebhook(String eventType, String deliveryId, byte[] rawBytes) {
        String payloadText = new String(rawBytes, StandardCharsets.UTF_8);
        JsonNode root;
        try {
            root = objectMapper.readTree(payloadText);
        } catch (Exception ex) {
            return ReceiveResult.BAD_PAYLOAD;
        }

        String action = textOrNull(root.get("action"));
        Long installationId = root.hasNonNull("installation") && root.get("installation").hasNonNull("id")
                ? root.get("installation").get("id").asLong()
                : null;

        if (installationId == null) {
            return ReceiveResult.UNKNOWN_INSTALLATION;
        }

        List<UUID> workspaceIds = jdbcTemplate.query(
                "SELECT workspace_id FROM github_installation WHERE installation_id = ?",
                (rs, rowNum) -> rs.getObject("workspace_id", UUID.class),
                installationId
        );
        if (workspaceIds.isEmpty()) {
            return ReceiveResult.UNKNOWN_INSTALLATION;
        }
        UUID workspaceId = workspaceIds.get(0);

        boolean trackedRepo = true;
        if (REPO_SCOPED_EVENTS.contains(eventType)) {
            Long githubRepoId = root.hasNonNull("repository") && root.get("repository").hasNonNull("id")
                    ? root.get("repository").get("id").asLong()
                    : null;
            if (githubRepoId == null) {
                trackedRepo = false;
            } else {
                List<Boolean> trackedFlags = jdbcTemplate.query(
                        "SELECT tracked FROM github_repo WHERE workspace_id = ? AND github_repo_id = ?",
                        (rs, rowNum) -> rs.getBoolean("tracked"),
                        workspaceId,
                        githubRepoId
                );
                trackedRepo = !trackedFlags.isEmpty() && Boolean.TRUE.equals(trackedFlags.get(0));
            }
        }

        UUID eventId = UUID.randomUUID();
        String initialStatus = trackedRepo ? "RECEIVED" : "IGNORED";
        String storedPayload = trackedRepo ? payloadText : null;
        Instant now = Instant.now();

        int inserted = jdbcTemplate.update("""
                INSERT INTO webhook_event (
                    id, delivery_id, event_type, action, installation_id, workspace_id,
                    payload, status, attempts, next_attempt_at, received_at, processed_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, 0, ?, ?, ?)
                ON CONFLICT (delivery_id) DO NOTHING
                """,
                eventId,
                deliveryId,
                eventType,
                action,
                installationId,
                workspaceId,
                storedPayload,
                initialStatus,
                Timestamp.from(now),
                Timestamp.from(now),
                trackedRepo ? null : Timestamp.from(now)
        );

        if (inserted == 0) {
            return ReceiveResult.DUPLICATE;
        }

        if (trackedRepo) {
            try {
                processingService.processEventAsync(eventId);
            } catch (TaskRejectedException ex) {
                log.debug("Webhook executor queue full; event queued for scheduled sweep");
            }
        }

        return ReceiveResult.ACCEPTED;
    }

    private static String textOrNull(JsonNode node) {
        return node != null && !node.isNull() ? node.asText() : null;
    }

    public enum ReceiveResult {
        ACCEPTED,
        DUPLICATE,
        UNKNOWN_INSTALLATION,
        BAD_PAYLOAD
    }
}
