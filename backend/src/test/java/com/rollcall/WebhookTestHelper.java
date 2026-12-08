package com.rollcall;

import static org.junit.jupiter.api.Assertions.fail;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import org.springframework.jdbc.core.JdbcTemplate;

final class WebhookTestHelper {

    private WebhookTestHelper() {
    }

    static void awaitTerminalWebhookStatus(JdbcTemplate jdbcTemplate, UUID eventId) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        String lastStatus = null;
        while (Instant.now().isBefore(deadline)) {
            lastStatus = jdbcTemplate.queryForObject(
                    "SELECT status FROM webhook_event WHERE id = ?",
                    String.class,
                    eventId
            );
            if ("PROCESSED".equals(lastStatus) || "IGNORED".equals(lastStatus) || "FAILED".equals(lastStatus)) {
                return;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(100));
        }
        fail("Timed out after 10s waiting for webhook_event " + eventId + " to reach terminal status; last status=" + lastStatus);
    }

    static String awaitTerminalBackfillStatus(JdbcTemplate jdbcTemplate, UUID workspaceId) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        String lastStatus = null;
        while (Instant.now().isBefore(deadline)) {
            lastStatus = jdbcTemplate.queryForObject(
                    "SELECT status FROM backfill_job WHERE workspace_id = ?::uuid ORDER BY started_at DESC LIMIT 1",
                    String.class,
                    workspaceId.toString()
            );
            if ("COMPLETED".equals(lastStatus) || "PARTIAL".equals(lastStatus) || "FAILED".equals(lastStatus)) {
                return lastStatus;
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(100));
        }
        fail("Timed out after 10s waiting for backfill_job in workspace " + workspaceId + " to reach terminal status; last status=" + lastStatus);
        return lastStatus;
    }
}
