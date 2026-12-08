package com.rollcall.ingest;

import com.rollcall.github.GitHubRepo;
import com.rollcall.github.GitHubRepoRepository;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ScheduledIngestJobs {

    private static final Logger log = LoggerFactory.getLogger(ScheduledIngestJobs.class);
    private static final String INSTANCE_ID = UUID.randomUUID().toString();

    private final JdbcTemplate jdbcTemplate;
    private final IngestProperties properties;
    private final BackfillService backfillService;
    private final GitHubRepoRepository repoRepository;

    public ScheduledIngestJobs(
            JdbcTemplate jdbcTemplate,
            IngestProperties properties,
            BackfillService backfillService,
            GitHubRepoRepository repoRepository
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
        this.backfillService = backfillService;
        this.repoRepository = repoRepository;
    }

    @Scheduled(cron = "0 0 2 * * *", zone = "UTC")
    public void nightlyReconcile() {
        if (!tryAcquireLock("nightly_reconcile", Duration.ofMinutes(50))) {
            return;
        }
        Instant cutoff = Instant.now().minus(Duration.ofHours(properties.reconcileHours()));
        List<ActiveInstallation> installations = jdbcTemplate.query("""
                SELECT workspace_id, installation_id
                FROM github_installation
                WHERE status = 'ACTIVE'
                """,
                (rs, rowNum) -> new ActiveInstallation(
                        rs.getObject("workspace_id", UUID.class),
                        rs.getLong("installation_id")
                )
        );

        for (ActiveInstallation inst : installations) {
            try {
                List<GitHubRepo> tracked = repoRepository
                        .findAllByWorkspaceIdAndTrackedTrueOrderByFullNameAsc(inst.workspaceId());
                if (!tracked.isEmpty()) {
                    backfillService.syncTrackedRepos(
                            inst.workspaceId(),
                            inst.installationId(),
                            tracked,
                            cutoff,
                            properties.backfillMaxPrsPerRepo()
                    );
                }
            } catch (Exception ex) {
                log.warn("Nightly reconcile failed for installation: {}", ex.getClass().getSimpleName());
            }
        }
    }

    @Scheduled(cron = "0 30 2 * * *", zone = "UTC")
    public void dailyRetention() {
        if (!tryAcquireLock("daily_retention", Duration.ofMinutes(20))) {
            return;
        }
        Instant now = Instant.now();
        Instant payloadCutoff = now.minus(Duration.ofDays(properties.payloadRetentionDays()));
        Instant rowCutoff = now.minus(Duration.ofDays(properties.webhookRetentionDays()));

        jdbcTemplate.update(
                "UPDATE webhook_event SET payload = NULL WHERE payload IS NOT NULL AND received_at < ?",
                Timestamp.from(payloadCutoff)
        );
        jdbcTemplate.update(
                "DELETE FROM webhook_event WHERE received_at < ?",
                Timestamp.from(rowCutoff)
        );
        jdbcTemplate.update(
                "DELETE FROM github_install_state WHERE expires_at < ?",
                Timestamp.from(now)
        );
    }

    boolean tryAcquireLock(String lockName, Duration ttl) {
        Instant now = Instant.now();
        Instant lockedUntil = now.plus(ttl);
        int updated = jdbcTemplate.update("""
                INSERT INTO job_lock (name, locked_until, locked_by)
                VALUES (?, ?, ?)
                ON CONFLICT (name) DO UPDATE SET
                    locked_until = EXCLUDED.locked_until,
                    locked_by = EXCLUDED.locked_by
                WHERE job_lock.locked_until < ?
                """,
                lockName,
                Timestamp.from(lockedUntil),
                INSTANCE_ID,
                Timestamp.from(now)
        );
        return updated > 0;
    }

    private record ActiveInstallation(UUID workspaceId, long installationId) {
    }
}
