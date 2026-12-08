package com.rollcall;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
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
class WebhookAndIngestIntegrationTest {

        private static final String WEBHOOK_SECRET = "test-webhook-secret-m3";

        @Container
        static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
                        .withDatabaseName("rollcall_m3_test")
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
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", WebhookAndIngestIntegrationTest::generateFakeBase64Pem);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> WEBHOOK_SECRET);
        registry.add("GITHUB_API_BASE_URL", WIREMOCK::baseUrl);
        registry.add("GITHUB_WEB_BASE_URL", WIREMOCK::baseUrl);
        registry.add("ingest.webhook-max-body-bytes", () -> "1024");
    }

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private MemberIdentityUpsertService upsertService;

        @Autowired
        private JdbcTemplate jdbcTemplate;

        @Autowired
        private WebhookProcessingService processingService;

        @Autowired
        private BackfillService backfillService;

        @Autowired
        private ScheduledIngestJobs scheduledJobs;

        @BeforeEach
        void resetWireMock() {
                WIREMOCK.resetAll();
        }

        @Test
        void webhookSignatureContentTypeAndOversizedBodyValidation() throws Exception {
                byte[] body = "{\"action\":\"opened\",\"installation\":{\"id\":7001}}".getBytes(StandardCharsets.UTF_8);
                String validSig = sign(body);

                // Missing signature -> 401 empty body
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-missing-sig")
                                .content(body))
                                .andExpect(status().isUnauthorized())
                                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEmpty());

                // Wrong signature -> 401
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-wrong-sig")
                                .header("X-Hub-Signature-256",
                                                "sha256=0000000000000000000000000000000000000000000000000000000000000000")
                                .content(body))
                                .andExpect(status().isUnauthorized());

                // Tampered body -> 401
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-tampered")
                                .header("X-Hub-Signature-256", validSig)
                                .content("{\"action\":\"closed\",\"installation\":{\"id\":7001}}"))
                                .andExpect(status().isUnauthorized());

                // Wrong content-type -> 415
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.TEXT_PLAIN)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-wrong-ct")
                                .header("X-Hub-Signature-256", validSig)
                                .content(body))
                                .andExpect(status().isUnsupportedMediaType());

        // Real body > 1024 bytes with Content-Length -> 413
        String padExceed = " ".repeat(1000);
        byte[] oversizedBytes = ("{\"action\":\"opened\",\"installation\":{\"id\":7001},\"pad\":\"" + padExceed + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        assertThat(oversizedBytes.length).isGreaterThan(1024);
        mockMvc.perform(post("/api/github/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-GitHub-Delivery", "del-too-big")
                        .header("X-Hub-Signature-256", sign(oversizedBytes))
                        .content(oversizedBytes))
                .andExpect(status().isPayloadTooLarge());

        // Real body > 1024 bytes with unknown/chunked length (getContentLengthLong() == -1) -> 413 via readBoundedBytes
        String chunkedSig = sign(oversizedBytes);
        mockMvc.perform(servletContext -> {
                    org.springframework.mock.web.MockHttpServletRequest req =
                            new org.springframework.mock.web.MockHttpServletRequest(servletContext, "POST", "/api/github/webhook") {
                                @Override
                                public long getContentLengthLong() {
                                    return -1L;
                                }
                            };
                    req.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    req.addHeader("X-GitHub-Event", "pull_request");
                    req.addHeader("X-GitHub-Delivery", "del-too-big-chunked");
                    req.addHeader("X-Hub-Signature-256", chunkedSig);
                    req.setContent(oversizedBytes);
                    return req;
                })
                .andExpect(status().isPayloadTooLarge());

        // Real body exactly at 1024 bytes with valid signature -> 2xx accepted/ok (not 413)
        String baseExact = "{\"action\":\"opened\",\"installation\":{\"id\":7001},\"pad\":\"\"}";
        int neededPad = 1024 - baseExact.getBytes(StandardCharsets.UTF_8).length;
        byte[] exactBytes = ("{\"action\":\"opened\",\"installation\":{\"id\":7001},\"pad\":\"" + "x".repeat(neededPad) + "\"}")
                .getBytes(StandardCharsets.UTF_8);
        assertThat(exactBytes.length).isEqualTo(1024);
        mockMvc.perform(post("/api/github/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-GitHub-Delivery", "del-exact-limit")
                        .header("X-Hub-Signature-256", sign(exactBytes))
                        .content(exactBytes))
                .andExpect(status().is2xxSuccessful());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM webhook_event WHERE delivery_id IN ('del-missing-sig','del-wrong-sig','del-tampered','del-wrong-ct','del-too-big','del-too-big-chunked')",
                Integer.class
        )).isZero();
    }

        @Test
        void webhookIdempotencyTenancyLifecycleOutOfOrderAndFilters() throws Exception {
                RollCallPrincipal pmA = upsertUser("71001", "m3-pm-a", "M3 PM A");
                RollCallPrincipal pmB = upsertUser("71002", "m3-pm-b", "M3 PM B");
                UUID wsA = createWorkspace(pmA, "M3 Workspace A");
                UUID wsB = createWorkspace(pmB, "M3 Workspace B");

                connectAndTrackRepo(pmA, wsA, 7101L, "acme-a", 9101L, "acme-a/core");
                connectAndTrackRepo(pmB, wsB, 7102L, "acme-b", 9102L, "acme-b/web");

                // Unknown installation -> 200, nothing stored
                byte[] unknownInstBody = "{\"installation\":{\"id\":999999},\"repository\":{\"id\":9101}}"
                                .getBytes(StandardCharsets.UTF_8);
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-unknown-inst")
                                .header("X-Hub-Signature-256", sign(unknownInstBody))
                                .content(unknownInstBody))
                                .andExpect(status().isOk());
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM webhook_event WHERE delivery_id = 'del-unknown-inst'",
                                Integer.class)).isZero();

                // Untracked repo in wsA -> 202, stored as IGNORED with payload = NULL
                byte[] untrackedBody = "{\"action\":\"opened\",\"installation\":{\"id\":7101},\"repository\":{\"id\":999888}}"
                                .getBytes(StandardCharsets.UTF_8);
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-untracked")
                                .header("X-Hub-Signature-256", sign(untrackedBody))
                                .content(untrackedBody))
                                .andExpect(status().isAccepted());
                Map<String, Object> untrackedRow = jdbcTemplate.queryForMap(
                                "SELECT status, payload FROM webhook_event WHERE delivery_id = 'del-untracked'");
                assertThat(untrackedRow.get("status")).isEqualTo("IGNORED");
                assertThat(untrackedRow.get("payload")).isNull();

                // PR opened in wsA (installation 7101, repo 9101)
                String prOpenedJson = """
                                {
                                  "action": "opened",
                                  "installation": {"id": 7101},
                                  "repository": {"id": 9101},
                                  "pull_request": {
                                    "id": 50001,
                                    "number": 42,
                                    "title": "Add webhook receiver",
                                    "state": "open",
                                    "draft": false,
                                    "user": {"id": 1001, "login": "alice", "type": "User"},
                                    "base": {"ref": "main"},
                                    "head": {"ref": "feat/webhook", "sha": "sha-pr-42"},
                                    "additions": 120,
                                    "deletions": 10,
                                    "changed_files": 4,
                                    "created_at": "2026-12-08T10:00:00Z",
                                    "updated_at": "2026-12-08T10:05:00Z"
                                  }
                                }
                                """;
                byte[] prOpenedBytes = prOpenedJson.getBytes(StandardCharsets.UTF_8);

                // First delivery -> 202
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-pr-open-1")
                                .header("X-Hub-Signature-256", sign(prOpenedBytes))
                                .content(prOpenedBytes))
                                .andExpect(status().isAccepted());

                // Duplicate delivery -> 200, still 1 row
                mockMvc.perform(post("/api/github/webhook")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header("X-GitHub-Event", "pull_request")
                                .header("X-GitHub-Delivery", "del-pr-open-1")
                                .header("X-Hub-Signature-256", sign(prOpenedBytes))
                                .content(prOpenedBytes))
                                .andExpect(status().isOk());
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM webhook_event WHERE delivery_id = 'del-pr-open-1'",
                                Integer.class)).isEqualTo(1);

                UUID openEventId = jdbcTemplate.queryForObject(
                                "SELECT id FROM webhook_event WHERE delivery_id = 'del-pr-open-1'", UUID.class);
                processingService.processSingleEvent(openEventId);

                // Ensure workspace B has 0 PRs (strict tenant isolation)
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM pull_request WHERE workspace_id = ?::uuid", Integer.class,
                                wsB.toString())).isZero();

                // Out-of-order older edited event (updated_at 10:01 < 10:05) must NOT overwrite
                // title
                String olderPrJson = prOpenedJson
                                .replace("\"title\": \"Add webhook receiver\"", "\"title\": \"STALE_OLDER_TITLE\"")
                                .replace("\"action\": \"opened\"", "\"action\": \"edited\"")
                                .replace("2026-12-08T10:05:00Z", "2026-12-08T10:01:00Z");
                sendAndProcess("pull_request", "del-pr-stale", olderPrJson);
                String storedTitle = jdbcTemplate.queryForObject(
                                "SELECT title FROM pull_request WHERE workspace_id = ?::uuid AND number = 42",
                                String.class, wsA.toString());
                assertThat(storedTitle).isEqualTo("Add webhook receiver");

                // PR review submitted
                String reviewJson = """
                                {
                                  "action": "submitted",
                                  "installation": {"id": 7101},
                                  "repository": {"id": 9101},
                                  "pull_request": {
                                    "id": 50001, "number": 42, "title": "Add webhook receiver", "state": "open",
                                    "user": {"id": 1001, "login": "alice", "type": "User"},
                                    "base": {"ref": "main"}, "head": {"ref": "feat/webhook", "sha": "sha-pr-42"},
                                    "created_at": "2026-12-08T10:00:00Z", "updated_at": "2026-12-08T10:05:00Z"
                                  },
                                  "review": {
                                    "id": 60001,
                                    "user": {"id": 1002, "login": "bob", "type": "User"},
                                    "state": "approved",
                                    "submitted_at": "2026-12-08T10:10:00Z"
                                  }
                                }
                                """;
                sendAndProcess("pull_request_review", "del-review-1", reviewJson);

                // Check run completed
                String checkRunJson = """
                                {
                                  "action": "completed",
                                  "installation": {"id": 7101},
                                  "repository": {"id": 9101},
                                  "check_run": {
                                    "id": 70001,
                                    "head_sha": "sha-pr-42",
                                    "name": "ci/verify",
                                    "status": "completed",
                                    "conclusion": "success",
                                    "started_at": "2026-12-08T10:11:00Z",
                                    "completed_at": "2026-12-08T10:12:00Z"
                                  }
                                }
                                """;
                sendAndProcess("check_run", "del-check-1", checkRunJson);

                // PR merged -> state becomes 'merged'
                String mergedJson = """
                                {
                                  "action": "closed",
                                  "installation": {"id": 7101},
                                  "repository": {"id": 9101},
                                  "pull_request": {
                                    "id": 50001,
                                    "number": 42,
                                    "title": "Add webhook receiver",
                                    "state": "closed",
                                    "draft": false,
                                    "user": {"id": 1001, "login": "alice", "type": "User"},
                                    "base": {"ref": "main"},
                                    "head": {"ref": "feat/webhook", "sha": "sha-pr-42"},
                                    "created_at": "2026-12-08T10:00:00Z",
                                    "updated_at": "2026-12-08T10:15:00Z",
                                    "closed_at": "2026-12-08T10:15:00Z",
                                    "merged_at": "2026-12-08T10:15:00Z",
                                    "merged_by": {"id": 1002, "login": "bob", "type": "User"}
                                  }
                                }
                                """;
                sendAndProcess("pull_request", "del-pr-merged", mergedJson);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT state FROM pull_request WHERE workspace_id = ?::uuid AND number = 42",
                String.class, wsA.toString()
        )).isEqualTo("merged");

        // Late older event (updated_at 10:10 < 10:15) with state='open' must NOT revert 'merged'
        String lateOlderOpenJson = mergedJson
                .replace("\"action\": \"closed\"", "\"action\": \"reopened\"")
                .replace("\"state\": \"closed\"", "\"state\": \"open\"")
                .replace("\"merged_at\": \"2026-12-08T10:15:00Z\",", "")
                .replace("2026-12-08T10:15:00Z", "2026-12-08T10:10:00Z");
        sendAndProcess("pull_request", "del-pr-late-older-open", lateOlderOpenJson);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT state FROM pull_request WHERE workspace_id = ?::uuid AND number = 42",
                String.class, wsA.toString()
        )).isEqualTo("merged");

        // Equal-timestamp event (updated_at == 10:15) with state='open' must NOT revert 'merged'
        String equalTsOpenJson = mergedJson
                .replace("\"action\": \"closed\"", "\"action\": \"reopened\"")
                .replace("\"state\": \"closed\"", "\"state\": \"open\"")
                .replace("\"merged_at\": \"2026-12-08T10:15:00Z\",", "");
        sendAndProcess("pull_request", "del-pr-equal-ts-open", equalTsOpenJson);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT state FROM pull_request WHERE workspace_id = ?::uuid AND number = 42",
                String.class, wsA.toString()
        )).isEqualTo("merged");

        // Closed PR with merged=true and null merged_at also resolves to state 'merged'
        String mergedFlagOnlyJson = """
                {
                  "action": "closed",
                  "installation": {"id": 7101},
                  "repository": {"id": 9101},
                  "pull_request": {
                    "id": 50002,
                    "number": 43,
                    "title": "Merged flag only",
                    "state": "closed",
                    "merged": true,
                    "draft": false,
                    "user": {"id": 1001, "login": "alice", "type": "User"},
                    "base": {"ref": "main"},
                    "head": {"ref": "feat/flag", "sha": "sha-pr-43"},
                    "created_at": "2026-12-08T10:00:00Z",
                    "updated_at": "2026-12-08T10:20:00Z"
                  }
                }
                """;
        sendAndProcess("pull_request", "del-pr-merged-flag", mergedFlagOnlyJson);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT state FROM pull_request WHERE workspace_id = ?::uuid AND number = 43",
                String.class, wsA.toString()
        )).isEqualTo("merged");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pr_review WHERE workspace_id = ?::uuid",
                Integer.class, wsA.toString()
        )).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM check_run WHERE workspace_id = ?::uuid AND conclusion = 'success'",
                Integer.class, wsA.toString()
        )).isEqualTo(1);

                // Push with 1 real commit, 1 lockfile-only commit, 1 bot commit -> only real
                // commit stored
                String pushJson = """
                                {
                                  "ref": "refs/heads/feat/webhook",
                                  "installation": {"id": 7101},
                                  "repository": {"id": 9101},
                                  "sender": {"id": 1001, "login": "alice", "type": "User"},
                                  "commits": [
                                    {
                                      "id": "sha-pr-42",
                                      "message": "feat: add ingest\\n\\nDetailed body",
                                      "timestamp": "2026-12-08T10:02:00Z",
                                      "author": {"name": "Alice", "username": "alice"},
                                      "added": ["src/App.java"],
                                      "modified": [],
                                      "removed": []
                                    },
                                    {
                                      "id": "sha-lock-only",
                                      "message": "chore: update lockfile",
                                      "timestamp": "2026-12-08T10:03:00Z",
                                      "author": {"name": "Alice", "username": "alice"},
                                      "added": [],
                                      "modified": ["package-lock.json", "dist/app.min.js"],
                                      "removed": []
                                    },
                                    {
                                      "id": "sha-bot-commit",
                                      "message": "chore: bump deps",
                                      "timestamp": "2026-12-08T10:04:00Z",
                                      "author": {"name": "dependabot[bot]", "username": "dependabot[bot]"},
                                      "added": [],
                                      "modified": ["pom.xml"],
                                      "removed": []
                                    }
                                  ]
                                }
                                """;
                sendAndProcess("push", "del-push-1", pushJson);

                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM commit WHERE workspace_id = ?::uuid",
                                Integer.class, wsA.toString())).isEqualTo(1);
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT message_subject FROM commit WHERE workspace_id = ?::uuid AND sha = 'sha-pr-42'",
                                String.class, wsA.toString())).isEqualTo("feat: add ingest");
        }

        @Test
        void backfillRateLimitPartialIngestStatusAndScheduledRetention() throws Exception {
                RollCallPrincipal pm = upsertUser("71003", "m3-bf-pm", "M3 BF PM");
                RollCallPrincipal dev = upsertUser("71004", "m3-bf-dev", "M3 BF Dev");
                UUID wsId = createWorkspace(pm, "Backfill Workspace");
                inviteAndAccept(pm, wsId, "DEVELOPER", dev);
                connectAndTrackRepo(pm, wsId, 7103L, "acme-bf", 9103L, "acme-bf/service");

                // Developer gets 403 on backfill & ingest status
                mockMvc.perform(post("/api/workspaces/{id}/github/backfill", wsId)
                                .with(oauth2Login().oauth2User(dev)).with(csrf()))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/api/workspaces/{id}/ingest/status", wsId)
                                .with(oauth2Login().oauth2User(dev)))
                                .andExpect(status().isForbidden());

        // Stub WireMock for backfill (low rate limit remaining = 50 -> triggers PARTIAL)
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/7103/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"bf-token\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme-bf/service/pulls?state=all&sort=updated&direction=desc&per_page=100&page=1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "150")
                        .withBody("""
                                [{
                                  "id": 8801, "number": 10, "title": "Initial PR", "state": "open", "draft": false,
                                  "user": {"id": 2001, "login": "alice", "type": "User"},
                                  "base": {"ref": "main"}, "head": {"ref": "feat/x", "sha": "sha-bf-10"},
                                  "created_at": "2026-12-07T10:00:00Z", "updated_at": "2026-12-08T10:00:00Z"
                                }]
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme-bf/service/pulls/10"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "49")
                        .withBody("""
                                {
                                  "id": 8801, "number": 10, "title": "Initial PR", "state": "open", "draft": false,
                                  "user": {"id": 2001, "login": "alice", "type": "User"},
                                  "base": {"ref": "main"}, "head": {"ref": "feat/x", "sha": "sha-bf-10"},
                                  "additions": 12, "deletions": 3, "changed_files": 2,
                                  "created_at": "2026-12-07T10:00:00Z", "updated_at": "2026-12-08T10:00:00Z"
                                }
                                """)));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme-bf/service/pulls/10/reviews?per_page=100&page=1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "48")
                        .withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme-bf/service/commits/sha-bf-10/check-runs?per_page=100&page=1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "47")
                        .withBody("{\"check_runs\":[]}")));
        WIREMOCK.stubFor(WireMock.get(WireMock.urlPathEqualTo("/repos/acme-bf/service/issues"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

                // Run backfill job synchronously via executeBackfillJob after inserting RUNNING
                // job
                UUID jobId = UUID.randomUUID();
                jdbcTemplate.update(
                                "INSERT INTO backfill_job (id, workspace_id, status, started_at, counts) VALUES (?, ?, 'RUNNING', ?, '{}'::jsonb)",
                                jobId, wsId, Timestamp.from(Instant.now()));

                // Duplicate RUNNING job via endpoint returns 409
                mockMvc.perform(post("/api/workspaces/{id}/github/backfill", wsId)
                                .with(oauth2Login().oauth2User(pm)).with(csrf()))
                                .andExpect(status().isConflict());

                backfillService.executeBackfillJob(jobId, wsId);

                mockMvc.perform(get("/api/workspaces/{id}/github/backfill", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("PARTIAL"))
                                .andExpect(jsonPath("$.counts.prs").value(1))
                                .andExpect(jsonPath("$.counts.rateLimitStopped").value(true));

                // Verify ingest status endpoint
                mockMvc.perform(get("/api/workspaces/{id}/ingest/status", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.trackedRepos[0].fullName").value("acme-bf/service"))
                                .andExpect(jsonPath("$.trackedRepos[0].pullRequests").value(1))
                                .andExpect(jsonPath("$.latestBackfillJob.status").value("PARTIAL"));

                // Verify retention job nulls payloads > 14d and deletes rows > 90d
                Instant now = Instant.now();
                jdbcTemplate.update(
                                """
                                                INSERT INTO webhook_event (id, delivery_id, event_type, installation_id, workspace_id, payload, status, received_at)
                                                VALUES (?, 'del-old-payload', 'push', 7103, ?, '{"x":1}'::jsonb, 'PROCESSED', ?)
                                                """,
                                UUID.randomUUID(), wsId, Timestamp.from(now.minus(20, ChronoUnit.DAYS)));
                jdbcTemplate.update(
                                """
                                                INSERT INTO webhook_event (id, delivery_id, event_type, installation_id, workspace_id, payload, status, received_at)
                                                VALUES (?, 'del-very-old', 'push', 7103, ?, '{"x":1}'::jsonb, 'PROCESSED', ?)
                                                """,
                                UUID.randomUUID(), wsId, Timestamp.from(now.minus(95, ChronoUnit.DAYS)));

                scheduledJobs.dailyRetention();

                Map<String, Object> oldPayloadRow = jdbcTemplate.queryForMap(
                                "SELECT payload FROM webhook_event WHERE delivery_id = 'del-old-payload'");
                assertThat(oldPayloadRow.get("payload")).isNull();
                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM webhook_event WHERE delivery_id = 'del-very-old'", Integer.class))
                                .isZero();
        }

    @Test
    void backfillStopsBeforeStoringWhenRateLimitAlreadyLow() throws Exception {
        RollCallPrincipal pm = upsertUser("72010", "m3-rl-low-pm", "M3 RL Low PM");
        UUID wsId = createWorkspace(pm, "RL Low Start WS");
        connectAndTrackRepo(pm, wsId, 7104L, "acme-low", 9104L, "acme-low/service");

        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/7104/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"bf-low-token\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/repos/acme-low/service/pulls?state=all&sort=updated&direction=desc&per_page=100&page=1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "50")
                        .withBody("""
                                [{
                                  "id": 8899, "number": 99, "title": "Should Not Fetch Detail", "state": "open", "draft": false,
                                  "user": {"id": 2001, "login": "alice", "type": "User"},
                                  "base": {"ref": "main"}, "head": {"ref": "feat/low", "sha": "sha-low-99"},
                                  "created_at": "2026-12-07T10:00:00Z", "updated_at": "2026-12-08T10:00:00Z"
                                }]
                                """)));

        UUID jobId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO backfill_job (id, workspace_id, status, started_at, counts) VALUES (?, ?, 'RUNNING', ?, '{}'::jsonb)",
                jobId, wsId, Timestamp.from(Instant.now())
        );
        backfillService.executeBackfillJob(jobId, wsId);

        mockMvc.perform(get("/api/workspaces/{id}/github/backfill", wsId)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIAL"))
                .andExpect(jsonPath("$.counts.prs").value(0))
                .andExpect(jsonPath("$.counts.rateLimitStopped").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pull_request WHERE workspace_id = ?::uuid",
                Integer.class, wsId.toString()
        )).isZero();
    }

    private void sendAndProcess(String eventType, String deliveryId, String json) throws Exception {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/github/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-GitHub-Event", eventType)
                        .header("X-GitHub-Delivery", deliveryId)
                        .header("X-Hub-Signature-256", sign(bytes))
                        .content(bytes))
                .andExpect(status().isAccepted());
        UUID id = jdbcTemplate.queryForObject(
                "SELECT id FROM webhook_event WHERE delivery_id = ?", UUID.class, deliveryId
        );
        processingService.processSingleEvent(id);
        WebhookTestHelper.awaitTerminalWebhookStatus(jdbcTemplate, id);
    }

        private static String sign(byte[] rawBody) throws Exception {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
                return "sha256=" + HexFormat.of().formatHex(mac.doFinal(rawBody));
        }

        private RollCallPrincipal upsertUser(String externalId, String login, String name) {
                return upsertService.upsertGithubUser(externalId, login, name, null, login + "@acme.dev",
                                Map.of("id", externalId, "login", login));
        }

        private UUID createWorkspace(RollCallPrincipal pm, String name) throws Exception {
                MvcResult res = mockMvc.perform(post("/api/workspaces")
                                .with(oauth2Login().oauth2User(pm)).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"" + name + "\"}"))
                                .andExpect(status().isCreated())
                                .andReturn();
                return UUID.fromString(
                                objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
        }

        private void inviteAndAccept(RollCallPrincipal pm, UUID wsId, String role, RollCallPrincipal invitee)
                        throws Exception {
                MvcResult inv = mockMvc.perform(post("/api/workspaces/{id}/invites", wsId)
                                .with(oauth2Login().oauth2User(pm)).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"" + role + "\"}"))
                                .andExpect(status().isCreated()).andReturn();
                String token = objectMapper.readTree(inv.getResponse().getContentAsString()).get("token").asText();
                mockMvc.perform(post("/api/invites/accept")
                                .with(oauth2Login().oauth2User(invitee)).with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"token\":\"" + token + "\"}"))
                                .andExpect(status().isOk());
        }

        private void connectAndTrackRepo(
                        RollCallPrincipal pm,
                        UUID wsId,
                        long installationId,
                        String accountLogin,
                        long githubRepoId,
                        String fullName) throws Exception {
                MvcResult urlRes = mockMvc.perform(post("/api/workspaces/{id}/github/install-url", wsId)
                                .with(oauth2Login().oauth2User(pm)).with(csrf()))
                                .andExpect(status().isOk()).andReturn();
                String nonce = URI
                                .create(objectMapper.readTree(urlRes.getResponse().getContentAsString()).get("url")
                                                .asText())
                                .getQuery().replace("state=", "");

                WIREMOCK.stubFor(WireMock.post(urlEqualTo("/login/oauth/access_token"))
                                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                                                .withBody("{\"access_token\":\"ut-" + installationId + "\"}")));
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/user/installations?per_page=100&page=1"))
                                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                                                .withBody("{\"installations\":[{\"id\":" + installationId
                                                                + ",\"account\":{\"id\":1,\"login\":\"" + accountLogin
                                                                + "\",\"type\":\"Organization\"},\"repository_selection\":\"selected\"}]}")));
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/" + installationId))
                                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                                                .withBody("{\"id\":" + installationId
                                                                + ",\"account\":{\"id\":1,\"login\":\"" + accountLogin
                                                                + "\",\"type\":\"Organization\"},\"repository_selection\":\"selected\"}")));

                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm))
                                .param("installation_id", String.valueOf(installationId))
                                .param("setup_action", "install")
                                .param("code", "code-" + installationId)
                                .param("state", nonce))
                                .andExpect(status().isFound());

                // Insert tracked github_repo directly so this helper does not trigger async
                // backfill
                UUID instRowId = jdbcTemplate.queryForObject(
                                "SELECT id FROM github_installation WHERE workspace_id = ?::uuid", UUID.class,
                                wsId.toString());
                jdbcTemplate.update(
                                """
                                                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name, private, default_branch, tracked)
                                                VALUES (?, ?::uuid, ?, ?, ?, true, 'main', true)
                                                """,
                                UUID.randomUUID(), wsId.toString(), instRowId, githubRepoId, fullName);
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
