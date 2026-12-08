package com.rollcall;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.auth.RollCallPrincipal;
import com.rollcall.ingest.BackfillService;
import com.rollcall.ingest.ScheduledIngestJobs;
import com.rollcall.ingest.WebhookProcessingService;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class IngestEdgeCasesIntegrationTest {

    private static final String WEBHOOK_SECRET = "test-webhook-secret-m3-edge";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_m3_edge_test")
            .withUsername("rollcall_test")
            .withPassword("rollcall_test");

    static final WireMockServer WIREMOCK = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());

    static {
        WIREMOCK.start();
    }

    @AfterAll
    static void stopWireMock() {
        WIREMOCK.stop();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("DATABASE_URL", POSTGRES::getJdbcUrl);
        registry.add("DATABASE_DIRECT_URL", POSTGRES::getJdbcUrl);
        registry.add("DATABASE_USER", POSTGRES::getUsername);
        registry.add("DATABASE_PASSWORD", POSTGRES::getPassword);
        registry.add("SPRING_PROFILES_ACTIVE", () -> "dev");
        registry.add("APP_BASE_URL", () -> "https://rollcall.example.com");
        registry.add("GITHUB_OAUTH_CLIENT_ID", () -> "test-github-client-id");
        registry.add("GITHUB_OAUTH_CLIENT_SECRET", () -> "test-github-client-secret");
        registry.add("GITHUB_APP_ID", () -> "54321");
        registry.add("GITHUB_APP_SLUG", () -> "rollcall-dev");
        registry.add("GITHUB_APP_CLIENT_ID", () -> "test-app-client-id");
        registry.add("GITHUB_APP_CLIENT_SECRET", () -> "test-app-client-secret");
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", IngestEdgeCasesIntegrationTest::generateFakeBase64Pem);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> WEBHOOK_SECRET);
        registry.add("GITHUB_API_BASE_URL", WIREMOCK::baseUrl);
        registry.add("GITHUB_WEB_BASE_URL", WIREMOCK::baseUrl);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberIdentityUpsertService upsertService;

    @Autowired
    private WebhookProcessingService webhookProcessingService;

    @Autowired
    private BackfillService backfillService;

    @Autowired
    private ScheduledIngestJobs scheduledIngestJobs;

    @BeforeEach
    void resetState() {
        WIREMOCK.resetAll();
        jdbcTemplate.execute("""
                TRUNCATE TABLE job_lock, backfill_job, issue, commit, check_run, pr_review, pull_request,
                    webhook_event, github_repo, github_install_state, github_installation,
                    invite, workspace_member, workspace, member_identity, member
                CASCADE
                """);
    }

    @Test
    void staleProcessingReclaimCapFreshAndConcurrentSweeps() throws Exception {
        RollCallPrincipal pm = upsertUser("5001", "pm-lease", "PM Lease");
        UUID wsId = createWorkspace(pm, "Lease WS");
        connectAndTrackRepo(pm, wsId, 95001L, "acme", 96001L, "acme/lease-repo");

        String validPrPayload = """
                {
                  "action": "opened",
                  "installation": {"id": 95001},
                  "repository": {"id": 96001, "full_name": "acme/lease-repo", "default_branch": "main"},
                  "pull_request": {
                    "id": 991001, "number": 10, "title": "Lease PR", "state": "open", "draft": false,
                    "user": {"id": 10, "login": "alice", "type": "User"},
                    "head": {"sha": "lease-sha-1", "ref": "feat"},
                    "base": {"ref": "main"},
                    "created_at": "2026-01-01T10:00:00Z", "updated_at": "2026-01-01T10:00:00Z"
                  }
                }
                """;

        // 1. Stale PROCESSING row (attempts = 0, lease expired) -> reclaimed to RECEIVED (attempts=1), then processed in sweep
        UUID staleReclaimId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO webhook_event
                    (id, delivery_id, event_type, action, installation_id, workspace_id, payload, status, attempts, received_at, next_attempt_at)
                VALUES (?, ?, 'pull_request', 'opened', 95001, ?::uuid, ?::jsonb, 'PROCESSING', 0, ?, ?)
                """,
                staleReclaimId, "del-stale-reclaim", wsId.toString(), validPrPayload,
                Timestamp.from(Instant.now().minus(15, ChronoUnit.MINUTES)),
                Timestamp.from(Instant.now().minus(30, ChronoUnit.SECONDS)));

        // 2. Stale PROCESSING row at attempt cap (attempts = 4, max = 5) -> FAILED with STUCK_PROCESSING
        UUID staleCapId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO webhook_event
                    (id, delivery_id, event_type, action, installation_id, workspace_id, payload, status, attempts, received_at, next_attempt_at)
                VALUES (?, ?, 'pull_request', 'opened', 95001, ?::uuid, '{}'::jsonb, 'PROCESSING', 4, ?, ?)
                """,
                staleCapId, "del-stale-cap", wsId.toString(),
                Timestamp.from(Instant.now().minus(30, ChronoUnit.MINUTES)),
                Timestamp.from(Instant.now().minus(30, ChronoUnit.SECONDS)));

        // 3. Fresh PROCESSING row (lease expires in 5 min) -> untouched
        UUID freshId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO webhook_event
                    (id, delivery_id, event_type, action, installation_id, workspace_id, payload, status, attempts, received_at, next_attempt_at)
                VALUES (?, ?, 'pull_request', 'opened', 95001, ?::uuid, '{}'::jsonb, 'PROCESSING', 0, ?, ?)
                """,
                freshId, "del-fresh", wsId.toString(),
                Timestamp.from(Instant.now().minus(1, ChronoUnit.MINUTES)),
                Timestamp.from(Instant.now().plus(5, ChronoUnit.MINUTES)));

        // Run two sweeps concurrently to verify SKIP LOCKED prevents double-processing
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        Future<?> f1 = pool.submit(() -> {
            startGate.await();
            webhookProcessingService.sweepPendingEvents();
            return null;
        });
        Future<?> f2 = pool.submit(() -> {
            startGate.await();
            webhookProcessingService.sweepPendingEvents();
            return null;
        });
        startGate.countDown();
        f1.get();
        f2.get();
        pool.shutdown();

        Map<String, Object> reclaimedRow = jdbcTemplate.queryForMap(
                "SELECT status, attempts FROM webhook_event WHERE id = ?", staleReclaimId);
        assertThat(reclaimedRow.get("status")).isEqualTo("PROCESSED");
        assertThat(((Number) reclaimedRow.get("attempts")).intValue()).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pull_request WHERE workspace_id = ?::uuid AND number = 10",
                Integer.class, wsId.toString())).isEqualTo(1);

        Map<String, Object> capRow = jdbcTemplate.queryForMap(
                "SELECT status, attempts, last_error FROM webhook_event WHERE id = ?", staleCapId);
        assertThat(capRow.get("status")).isEqualTo("FAILED");
        assertThat(((Number) capRow.get("attempts")).intValue()).isEqualTo(5);
        assertThat(capRow.get("last_error")).isEqualTo("STUCK_PROCESSING");

        Map<String, Object> freshRow = jdbcTemplate.queryForMap(
                "SELECT status, attempts FROM webhook_event WHERE id = ?", freshId);
        assertThat(freshRow.get("status")).isEqualTo("PROCESSING");
        assertThat(((Number) freshRow.get("attempts")).intValue()).isEqualTo(0);
    }

    @Test
    void installationLifecycleAndRepositoriesWebhooksPreserveHistoryAndNeverAutoTrack() throws Exception {
        RollCallPrincipal pm = upsertUser("5002", "pm-inst", "PM Inst");
        UUID wsId = createWorkspace(pm, "Inst Lifecycle WS");
        connectAndTrackRepo(pm, wsId, 95002L, "acme", 96002L, "acme/inst-repo");

        // Create a PR so we can verify removal keeps history
        sendAndProcess("pull_request", "del-inst-pr", """
                {
                  "action": "opened",
                  "installation": {"id": 95002},
                  "repository": {"id": 96002, "full_name": "acme/inst-repo", "default_branch": "main"},
                  "pull_request": {
                    "id": 992001, "number": 21, "title": "Keep History PR", "state": "open", "draft": false,
                    "user": {"id": 10, "login": "alice", "type": "User"},
                    "head": {"sha": "hist-sha", "ref": "feat"},
                    "base": {"ref": "main"},
                    "created_at": "2026-01-01T10:00:00Z", "updated_at": "2026-01-01T10:00:00Z"
                  }
                }
                """);

        // installation_repositories added -> tracked=false (never auto-tracks)
        sendAndProcess("installation_repositories", "del-repo-add", """
                {
                  "action": "added",
                  "installation": {"id": 95002},
                  "repositories_added": [
                    {"id": 96003, "full_name": "acme/new-untracked", "private": true}
                  ]
                }
                """);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT tracked FROM github_repo WHERE workspace_id = ?::uuid AND github_repo_id = 96003",
                Boolean.class, wsId.toString())).isFalse();

        // installation_repositories removed -> tracked=false, PR history preserved
        sendAndProcess("installation_repositories", "del-repo-rem", """
                {
                  "action": "removed",
                  "installation": {"id": 95002},
                  "repositories_removed": [
                    {"id": 96002, "full_name": "acme/inst-repo"}
                  ]
                }
                """);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT tracked FROM github_repo WHERE workspace_id = ?::uuid AND github_repo_id = 96002",
                Boolean.class, wsId.toString())).isFalse();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pull_request WHERE workspace_id = ?::uuid AND number = 21",
                Integer.class, wsId.toString())).isEqualTo(1);

        // installation suspend -> ERROR / SUSPENDED
        sendAndProcess("installation", "del-inst-suspend", """
                {"action": "suspend", "installation": {"id": 95002}}
                """);
        Map<String, Object> suspended = jdbcTemplate.queryForMap(
                "SELECT status, last_error FROM github_installation WHERE workspace_id = ?::uuid", wsId.toString());
        assertThat(suspended.get("status")).isEqualTo("ERROR");
        assertThat(suspended.get("last_error")).isEqualTo("SUSPENDED");

        // installation unsuspend -> ACTIVE / null
        sendAndProcess("installation", "del-inst-unsuspend", """
                {"action": "unsuspend", "installation": {"id": 95002}}
                """);
        Map<String, Object> unsuspended = jdbcTemplate.queryForMap(
                "SELECT status, last_error FROM github_installation WHERE workspace_id = ?::uuid", wsId.toString());
        assertThat(unsuspended.get("status")).isEqualTo("ACTIVE");
        assertThat(unsuspended.get("last_error")).isNull();

        // installation deleted -> ERROR / UNINSTALLED
        sendAndProcess("installation", "del-inst-deleted", """
                {"action": "deleted", "installation": {"id": 95002}}
                """);
        Map<String, Object> deleted = jdbcTemplate.queryForMap(
                "SELECT status, last_error FROM github_installation WHERE workspace_id = ?::uuid", wsId.toString());
        assertThat(deleted.get("status")).isEqualTo("ERROR");
        assertThat(deleted.get("last_error")).isEqualTo("UNINSTALLED");
    }

    @Test
    void issuesAndMergeCommitsFilteredInWebhookAndBackfill() throws Exception {
        RollCallPrincipal pm = upsertUser("5003", "pm-filter", "PM Filter");
        UUID wsId = createWorkspace(pm, "Filter Edge WS");
        connectAndTrackRepo(pm, wsId, 95003L, "acme", 96004L, "acme/filter-repo");

        // 1. Webhook issues event WITH pull_request -> ignored; WITHOUT pull_request -> stored
        sendAndProcess("issues", "del-issue-is-pr", """
                {
                  "action": "opened",
                  "installation": {"id": 95003},
                  "repository": {"id": 96004, "full_name": "acme/filter-repo"},
                  "issue": {
                    "id": 8801, "number": 100, "title": "Actually a PR", "state": "open",
                    "user": {"id": 10, "login": "alice", "type": "User"},
                    "pull_request": {"url": "https://api.github.com/repos/acme/filter-repo/pulls/100"},
                    "created_at": "2026-01-01T10:00:00Z", "updated_at": "2026-01-01T10:00:00Z"
                  }
                }
                """);
        sendAndProcess("issues", "del-issue-real", """
                {
                  "action": "opened",
                  "installation": {"id": 95003},
                  "repository": {"id": 96004, "full_name": "acme/filter-repo"},
                  "issue": {
                    "id": 8802, "number": 101, "title": "Real Issue", "state": "open",
                    "user": {"id": 10, "login": "alice", "type": "User"},
                    "created_at": "2026-01-01T10:00:00Z", "updated_at": "2026-01-01T10:00:00Z"
                  }
                }
                """);

        // 2. Webhook push event with merge commit (2 parents) and normal commit (1 parent)
        sendAndProcess("push", "del-push-merge", """
                {
                  "ref": "refs/heads/main",
                  "installation": {"id": 95003},
                  "repository": {"id": 96004, "full_name": "acme/filter-repo", "default_branch": "main"},
                  "commits": [
                    {
                      "id": "merge-sha-1", "message": "Merge pull request #1",
                      "timestamp": "2026-01-01T11:00:00Z",
                      "author": {"username": "alice"},
                      "parents": ["p1", "p2"],
                      "added": ["src/A.java"], "modified": [], "removed": []
                    },
                    {
                      "id": "normal-sha-1", "message": "Real commit",
                      "timestamp": "2026-01-01T11:05:00Z",
                      "author": {"username": "alice"},
                      "parents": ["p1"],
                      "added": ["src/B.java"], "modified": [], "removed": []
                    }
                  ]
                }
                """);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM issue WHERE workspace_id = ?::uuid", Integer.class, wsId.toString())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT number FROM issue WHERE workspace_id = ?::uuid", Integer.class, wsId.toString())).isEqualTo(101);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM commit WHERE workspace_id = ?::uuid", Integer.class, wsId.toString())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT sha FROM commit WHERE workspace_id = ?::uuid", String.class, wsId.toString())).isEqualTo("normal-sha-1");

        // 3. Backfill: check issue PR filtering + commit merge/bot skipping + detail call counting
        stubAccessToken(95003L, "inst-tok-filter");
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/filter-repo/pulls.*"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(WireMock.urlPathEqualTo("/repos/acme/filter-repo/commits"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("""
                                [
                                  {
                                    "sha": "bf-merge",
                                    "commit": {"message": "Merge branch", "author": {"date": "2026-01-02T10:00:00Z"}},
                                    "author": {"id": 10, "login": "alice", "type": "User"},
                                    "parents": [{"sha": "p1"}, {"sha": "p2"}]
                                  },
                                  {
                                    "sha": "bf-bot",
                                    "commit": {"message": "Bump dep", "author": {"date": "2026-01-02T10:01:00Z"}},
                                    "author": {"id": 99, "login": "dependabot[bot]", "type": "Bot"},
                                    "parents": [{"sha": "p1"}]
                                  },
                                  {
                                    "sha": "bf-normal",
                                    "commit": {"message": "Fix bug", "author": {"date": "2026-01-02T10:02:00Z"}},
                                    "author": {"id": 10, "login": "alice", "type": "User"},
                                    "parents": [{"sha": "p1"}]
                                  }
                                ]
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme/filter-repo/commits/bf-normal"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("""
                                {"sha": "bf-normal", "files": [{"filename": "src/App.java"}]}
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/filter-repo/issues.*"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("""
                                [
                                  {
                                    "id": 8810, "number": 200, "title": "PR in issues API", "state": "open",
                                    "user": {"id": 10, "login": "alice", "type": "User"},
                                    "pull_request": {"url": "https://api.github.com/repos/acme/filter-repo/pulls/200"},
                                    "created_at": "2026-01-02T10:00:00Z", "updated_at": "2026-01-02T10:00:00Z"
                                  },
                                  {
                                    "id": 8811, "number": 201, "title": "Backfill Real Issue", "state": "open",
                                    "user": {"id": 10, "login": "alice", "type": "User"},
                                    "created_at": "2026-01-02T10:00:00Z", "updated_at": "2026-01-02T10:00:00Z"
                                  }
                                ]
                                """)));

        runBackfillSync(wsId);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM issue WHERE workspace_id = ?::uuid", Integer.class, wsId.toString())).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM commit WHERE workspace_id = ?::uuid", Integer.class, wsId.toString())).isEqualTo(2);

        // Verify detail calls were skipped for bf-merge and bf-bot, and made ONLY for bf-normal
        WIREMOCK.verify(0, getRequestedFor(urlEqualTo("/repos/acme/filter-repo/commits/bf-merge")));
        WIREMOCK.verify(0, getRequestedFor(urlEqualTo("/repos/acme/filter-repo/commits/bf-bot")));
        WIREMOCK.verify(1, getRequestedFor(urlEqualTo("/repos/acme/filter-repo/commits/bf-normal")));
    }

    @Test
    void backfillStopsAsPartialWhenRateLimitLowDuringCommitDetailCalls() throws Exception {
        RollCallPrincipal pm = upsertUser("5004", "pm-rl", "PM RL");
        UUID wsId = createWorkspace(pm, "RateLimit Detail WS");
        connectAndTrackRepo(pm, wsId, 95004L, "acme", 96005L, "acme/rl-repo");

        stubAccessToken(95004L, "inst-tok-rl");
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/rl-repo/pulls.*"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(WireMock.urlPathEqualTo("/repos/acme/rl-repo/commits"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("""
                                [
                                  {
                                    "sha": "rl-c1",
                                    "commit": {"message": "Commit 1", "author": {"date": "2026-01-02T10:00:00Z"}},
                                    "author": {"id": 10, "login": "alice", "type": "User"},
                                    "parents": [{"sha": "p1"}]
                                  },
                                  {
                                    "sha": "rl-c2",
                                    "commit": {"message": "Commit 2", "author": {"date": "2026-01-02T10:01:00Z"}},
                                    "author": {"id": 10, "login": "alice", "type": "User"},
                                    "parents": [{"sha": "p1"}]
                                  }
                                ]
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme/rl-repo/commits/rl-c1"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "10")
                        .withBody("""
                                {"sha": "rl-c1", "files": [{"filename": "src/One.java"}]}
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/rl-repo/issues.*"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "10")
                        .withBody("[]")));

        runBackfillSync(wsId);

        String jobStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM backfill_job WHERE workspace_id = ?::uuid ORDER BY started_at DESC LIMIT 1",
                String.class, wsId.toString());
        assertThat(jobStatus).isEqualTo("PARTIAL");
        WIREMOCK.verify(1, getRequestedFor(urlEqualTo("/repos/acme/rl-repo/commits/rl-c1")));
        WIREMOCK.verify(0, getRequestedFor(urlEqualTo("/repos/acme/rl-repo/commits/rl-c2")));
    }

    @Test
    void retryExponentialBackoffUpToMaxAttemptsAndProcessedReplayIsNoop() throws Exception {
        RollCallPrincipal pm = upsertUser("5005", "pm-retry", "PM Retry");
        UUID wsId = createWorkspace(pm, "Retry WS");
        connectAndTrackRepo(pm, wsId, 95005L, "acme", 96006L, "acme/retry-repo");

        // Valid tracked repo + malformed created_at timestamp triggers DateTimeParseException during processing
        UUID failEventId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO webhook_event
                    (id, delivery_id, event_type, action, installation_id, workspace_id, payload, status, attempts, received_at, next_attempt_at)
                VALUES (?, ?, 'pull_request', 'opened', 95005, ?::uuid, '{"action":"opened","repository":{"id":96006},"pull_request":{"id":1,"created_at":"not-a-timestamp"}}'::jsonb, 'RECEIVED', 0, ?, ?)
                """,
                failEventId, "del-fail-retry", wsId.toString(),
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));

        Instant prevNextAttempt = Instant.now();
        for (int expectedAttempt = 1; expectedAttempt <= 5; expectedAttempt++) {
            webhookProcessingService.processSingleEvent(failEventId);
            Map<String, Object> row = jdbcTemplate.queryForMap(
                    "SELECT status, attempts, next_attempt_at, last_error FROM webhook_event WHERE id = ?",
                    failEventId);
            assertThat(row.get("status")).isEqualTo("FAILED");
            assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(expectedAttempt);
            assertThat(row.get("last_error")).isNotNull();
            Instant nextAttempt = ((Timestamp) row.get("next_attempt_at")).toInstant();
            if (expectedAttempt < 5) {
                assertThat(nextAttempt).isAfter(prevNextAttempt.minusSeconds(1));
                prevNextAttempt = nextAttempt;
            }
        }

        // Already PROCESSED event replay is a no-op
        UUID processedId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO webhook_event
                    (id, delivery_id, event_type, installation_id, workspace_id, payload, status, attempts, received_at, processed_at)
                VALUES (?, ?, 'pull_request', 95005, ?::uuid, '{"action":"opened"}'::jsonb, 'PROCESSED', 0, ?, ?)
                """,
                processedId, "del-already-processed", wsId.toString(),
                Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));

        webhookProcessingService.processSingleEvent(processedId);
        Map<String, Object> processedRow = jdbcTemplate.queryForMap(
                "SELECT status, attempts FROM webhook_event WHERE id = ?", processedId);
        assertThat(processedRow.get("status")).isEqualTo("PROCESSED");
        assertThat(((Number) processedRow.get("attempts")).intValue()).isEqualTo(0);
    }

    @Test
    void jobLockContentionSkipsJobsAndNightlyReconcileIsIdempotent() throws Exception {
        RollCallPrincipal pm = upsertUser("5006", "pm-lock", "PM Lock");
        UUID wsId = createWorkspace(pm, "Lock WS");
        connectAndTrackRepo(pm, wsId, 95006L, "acme", 96007L, "acme/lock-repo");

        UUID oldEventId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO webhook_event
                    (id, delivery_id, event_type, installation_id, workspace_id, payload, status, attempts, received_at)
                VALUES (?, ?, 'ping', 95006, ?::uuid, '{}'::jsonb, 'PROCESSED', 0, ?)
                """,
                oldEventId, "del-old-ret", wsId.toString(),
                Timestamp.from(Instant.now().minus(40, ChronoUnit.DAYS)));

        // Lock both jobs from another instance
        jdbcTemplate.update("""
                INSERT INTO job_lock (name, locked_until, locked_by)
                VALUES ('nightly_reconcile', ?, 'other-node'), ('daily_retention', ?, 'other-node')
                """,
                Timestamp.from(Instant.now().plus(10, ChronoUnit.MINUTES)),
                Timestamp.from(Instant.now().plus(10, ChronoUnit.MINUTES)));

        scheduledIngestJobs.nightlyReconcile();
        scheduledIngestJobs.dailyRetention();

        // Contended jobs did not run
        WIREMOCK.verify(0, getRequestedFor(urlPathMatching("/repos/.*")));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM webhook_event WHERE id = ?", Integer.class, oldEventId)).isEqualTo(1);

        // Release locks and verify nightlyReconcile idempotency
        jdbcTemplate.update("DELETE FROM job_lock");

        stubAccessToken(95006L, "inst-tok-reconcile");
        String recentTs = Instant.now().minus(1, ChronoUnit.HOURS).toString();
        String prObjectJson = """
                {
                  "id": 996001, "number": 60, "title": "Reconcile PR", "state": "open", "draft": false,
                  "user": {"id": 10, "login": "alice", "type": "User"},
                  "head": {"sha": "rec-sha-1", "ref": "feat"},
                  "base": {"ref": "main"},
                  "created_at": "%s", "updated_at": "%s"
                }
                """.formatted(recentTs, recentTs);
        WIREMOCK.stubFor(WireMock.get(WireMock.urlPathEqualTo("/repos/acme/lock-repo/pulls"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody("[" + prObjectJson + "]")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme/lock-repo/pulls/60"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500")
                        .withBody(prObjectJson)));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/lock-repo/pulls/60/reviews.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/lock-repo/commits/rec-sha-1/check-runs.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("{\"check_runs\":[]}")));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/lock-repo/commits.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/lock-repo/issues.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));

        scheduledIngestJobs.nightlyReconcile();
        jdbcTemplate.update("DELETE FROM job_lock");
        scheduledIngestJobs.nightlyReconcile();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pull_request WHERE workspace_id = ?::uuid AND number = 60",
                Integer.class, wsId.toString())).isEqualTo(1);
    }

    @Test
    void putTrackedReposTriggersExactlyOneAutoBackfillForNewlyTrackedReposOnly() throws Exception {
        RollCallPrincipal pm = upsertUser("5007", "pm-autobf", "PM AutoBF");
        UUID wsId = createWorkspace(pm, "AutoBackfill WS");
        connectAndTrackRepo(pm, wsId, 95007L, "acme", 96008L, "acme/already-tracked");

        UUID instRowId = jdbcTemplate.queryForObject(
                "SELECT id FROM github_installation WHERE workspace_id = ?::uuid", UUID.class, wsId.toString());
        jdbcTemplate.update("""
                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name, private, default_branch, tracked)
                VALUES (?, ?::uuid, ?, 96009, 'acme/newly-tracked', true, 'main', false)
                """, UUID.randomUUID(), wsId.toString(), instRowId);

        stubAccessToken(95007L, "inst-tok-autobf");
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("""
                                {"repositories":[
                                  {"id":96008,"full_name":"acme/already-tracked","private":true,"default_branch":"main"},
                                  {"id":96009,"full_name":"acme/newly-tracked","private":true,"default_branch":"main"}
                                ]}
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/already-tracked/(pulls|commits|issues).*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/newly-tracked/pulls.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/newly-tracked/commits.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathMatching("/repos/acme/newly-tracked/issues.*"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "500").withBody("[]")));

        mockMvc.perform(put("/api/workspaces/{id}/github/repos/tracked", wsId)
                        .with(oauth2Login().oauth2User(pm)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"githubRepoIds\":[96008,96009]}"))
                .andExpect(status().isOk());

        // Poll up to 10s for async auto-backfill job to complete
        String status = WebhookTestHelper.awaitTerminalBackfillStatus(jdbcTemplate, wsId);

        assertThat(status).isEqualTo("COMPLETED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM backfill_job WHERE workspace_id = ?::uuid",
                Integer.class, wsId.toString())).isEqualTo(1);
        WIREMOCK.verify(1, getRequestedFor(urlPathMatching("/repos/acme/newly-tracked/pulls.*")));

        // Second PUT with the same set (no newly tracked repos) must NOT trigger another backfill
        mockMvc.perform(put("/api/workspaces/{id}/github/repos/tracked", wsId)
                        .with(oauth2Login().oauth2User(pm)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"githubRepoIds\":[96008,96009]}"))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM backfill_job WHERE workspace_id = ?::uuid",
                Integer.class, wsId.toString())).isEqualTo(1);
    }

    private void runBackfillSync(UUID wsId) {
        UUID jobId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO backfill_job (id, workspace_id, status, started_at)
                VALUES (?, ?::uuid, 'RUNNING', ?)
                """, jobId, wsId.toString(), Timestamp.from(Instant.now()));
        backfillService.executeBackfillJob(jobId, wsId);
    }

    private void stubAccessToken(long installationId, String token) {
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/" + installationId + "/access_tokens"))
                .willReturn(aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"" + token + "\",\"expires_at\":\"2030-01-01T00:00:00Z\"}")));
    }

    private void sendAndProcess(String eventType, String deliveryId, String json) throws Exception {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/github/webhook")
                        .header("X-GitHub-Event", eventType)
                        .header("X-GitHub-Delivery", deliveryId)
                        .header("X-Hub-Signature-256", sign(bytes))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bytes))
                .andExpect(status().isAccepted());
        UUID eventId = jdbcTemplate.queryForObject(
                "SELECT id FROM webhook_event WHERE delivery_id = ?", UUID.class, deliveryId);
        webhookProcessingService.processSingleEvent(eventId);
        WebhookTestHelper.awaitTerminalWebhookStatus(jdbcTemplate, eventId);
    }

    private static String sign(byte[] rawBody) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(rawBody));
    }

    private RollCallPrincipal upsertUser(String externalId, String login, String name) {
        return upsertService.upsertGithubUser(externalId, login, name, null, login + "@acme.dev", Map.of("id", externalId, "login", login));
    }

    private UUID createWorkspace(RollCallPrincipal pm, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/workspaces")
                        .with(oauth2Login().oauth2User(pm)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    private void connectAndTrackRepo(
            RollCallPrincipal pm,
            UUID wsId,
            long installationId,
            String accountLogin,
            long githubRepoId,
            String fullName
    ) throws Exception {
        MvcResult urlRes = mockMvc.perform(post("/api/workspaces/{id}/github/install-url", wsId)
                        .with(oauth2Login().oauth2User(pm)).with(csrf()))
                .andExpect(status().isOk()).andReturn();
        String nonce = URI.create(objectMapper.readTree(urlRes.getResponse().getContentAsString()).get("url").asText())
                .getQuery().replace("state=", "");

        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/login/oauth/access_token"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"access_token\":\"ut-" + installationId + "\"}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/user/installations?per_page=100&page=1"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"installations\":[{\"id\":" + installationId + ",\"account\":{\"id\":1,\"login\":\"" + accountLogin + "\",\"type\":\"Organization\"},\"repository_selection\":\"selected\"}]}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/" + installationId))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":" + installationId + ",\"account\":{\"id\":1,\"login\":\"" + accountLogin + "\",\"type\":\"Organization\"},\"repository_selection\":\"selected\"}")));

        mockMvc.perform(get("/api/github/install/callback")
                        .with(oauth2Login().oauth2User(pm))
                        .param("installation_id", String.valueOf(installationId))
                        .param("setup_action", "install")
                        .param("code", "code-" + installationId)
                        .param("state", nonce))
                .andExpect(status().isFound());

        UUID instRowId = jdbcTemplate.queryForObject(
                "SELECT id FROM github_installation WHERE workspace_id = ?::uuid", UUID.class, wsId.toString());
        jdbcTemplate.update("""
                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name, private, default_branch, tracked)
                VALUES (?, ?::uuid, ?, ?, ?, true, 'main', true)
                """, UUID.randomUUID(), wsId.toString(), instRowId, githubRepoId, fullName);
    }

    private static String generateFakeBase64Pem() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair kp = kpg.generateKeyPair();
            String b64Der = Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded());
            String pem = "-----BEGIN PRIVATE KEY-----\n" + b64Der + "\n-----END PRIVATE KEY-----\n";
            return Base64.getEncoder().encodeToString(pem.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
