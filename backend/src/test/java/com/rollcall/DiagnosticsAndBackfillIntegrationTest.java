package com.rollcall;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.auth.RollCallPrincipal;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
class DiagnosticsAndBackfillIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_m55_diag_test")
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
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", DiagnosticsAndBackfillIntegrationTest::generateFakePrivateKeyBase64);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> "test-webhook-secret-m55");
        registry.add("github.api-base-url", () -> WIREMOCK.baseUrl());
        registry.add("github.web-base-url", () -> WIREMOCK.baseUrl());
    }

    private static String generateFakePrivateKeyBase64() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            KeyPair kp = gen.generateKeyPair();
            String pem = "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(kp.getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
            return Base64.getEncoder().encodeToString(pem.getBytes());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MemberIdentityUpsertService memberIdentityUpsertService;

    @Autowired
    private ObjectMapper objectMapper;

    private RollCallPrincipal pmPrincipal;

    @BeforeEach
    void setup() {
        WIREMOCK.resetAll();
        jdbcTemplate.execute("""
                TRUNCATE TABLE flag_dismissal, workspace_settings,
                    check_run, commit, pr_review, pull_request, issue,
                    webhook_event, backfill_job,
                    github_repo, github_installation, github_install_state,
                    invite, workspace_member, workspace, member_identity, member
                CASCADE
                """);
        pmPrincipal = memberIdentityUpsertService.upsertGithubUser(
                "1001", "pm-user", "PM User", null, null, Map.of("id", 1001, "login", "pm-user"));
    }

    @Test
    void installationDiagnosticsFullCachedMissingAndFailureFallback() throws Exception {
        UUID wsFull = createWorkspaceAndInstallation("ws-full", 7001L, Instant.now());
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/7001"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "id": 7001,
                                  "account": {"id": 10, "login": "acme", "type": "Organization"},
                                  "repository_selection": "all",
                                  "permissions": {
                                    "metadata": "read",
                                    "pull_requests": "write",
                                    "contents": "read",
                                    "issues": "read",
                                    "checks": "read",
                                    "statuses": "admin"
                                  },
                                  "events": ["pull_request", "pull_request_review", "push", "check_run", "issues"],
                                  "suspended_at": null
                                }
                                """)));

        mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsFull)
                        .with(oauth2Login().oauth2User(pmPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosticsAvailable").value(true))
                .andExpect(jsonPath("$.repositorySelection").value("all"))
                .andExpect(jsonPath("$.grantedPermissions.metadata").value("read"))
                .andExpect(jsonPath("$.requiredPermissions.checks").value("read"))
                .andExpect(jsonPath("$.missingPermissions.length()").value(0))
                .andExpect(jsonPath("$.missingEvents.length()").value(0))
                .andExpect(jsonPath("$.suspendedAt").doesNotExist());

        // Second call within 60s uses cache (still 1 WireMock request)
        mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsFull)
                        .with(oauth2Login().oauth2User(pmPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosticsAvailable").value(true));

        WIREMOCK.verify(1, getRequestedFor(urlEqualTo("/app/installations/7001")));

        // Missing permissions, missing events, and suspended_at
        UUID wsMissing = createWorkspaceAndInstallation("ws-missing", 7002L, Instant.now());
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/7002"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "id": 7002,
                                  "account": {"id": 11, "login": "beta", "type": "Organization"},
                                  "repository_selection": "selected",
                                  "permissions": {
                                    "metadata": "read",
                                    "pull_requests": "read",
                                    "contents": "read",
                                    "issues": "none",
                                    "statuses": "read"
                                  },
                                  "events": ["pull_request", "pull_request_review", "check_run", "issues"],
                                  "suspended_at": "2026-01-15T10:00:00Z"
                                }
                                """)));

        mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsMissing)
                        .with(oauth2Login().oauth2User(pmPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosticsAvailable").value(true))
                .andExpect(jsonPath("$.missingPermissions[0]").value("issues"))
                .andExpect(jsonPath("$.missingPermissions[1]").value("checks"))
                .andExpect(jsonPath("$.missingEvents[0]").value("push"))
                .andExpect(jsonPath("$.suspendedAt").value("2026-01-15T10:00:00Z"));

        // Failure fallback: GitHub 500 -> diagnosticsAvailable=false, null live fields, never 500, no raw body leaked
        UUID wsFail = createWorkspaceAndInstallation("ws-fail", 7003L, Instant.now());
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/7003"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withBody("{\"message\":\"SECRET_GITHUB_INTERNAL_FAILURE\"}")));

        String failBody = mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsFail)
                        .with(oauth2Login().oauth2User(pmPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diagnosticsAvailable").value(false))
                .andExpect(jsonPath("$.grantedPermissions").doesNotExist())
                .andExpect(jsonPath("$.missingPermissions").doesNotExist())
                .andExpect(jsonPath("$.subscribedEvents").doesNotExist())
                .andExpect(jsonPath("$.missingEvents").doesNotExist())
                .andExpect(jsonPath("$.suspendedAt").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(failBody).doesNotContain("SECRET_GITHUB_INTERNAL_FAILURE");
    }

    @Test
    void ingestStatusWarningsCoverAllFourWarningCodes() throws Exception {
        Instant oldCreated = Instant.now().minus(15, ChronoUnit.MINUTES);
        UUID wsId = createWorkspaceAndInstallation("ws-warn", 7101L, oldCreated);
        jdbcTemplate.update("""
                INSERT INTO backfill_job (id, workspace_id, status, started_at, finished_at, counts)
                VALUES (?, ?, 'PARTIAL', ?, ?, '{"repoErrors":[{"repo":"acme/api","code":"REPO_FORBIDDEN"}]}'::jsonb)
                """, UUID.randomUUID(), wsId, Timestamp.from(oldCreated), Timestamp.from(oldCreated));

        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/7101"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                {
                                  "id": 7101,
                                  "account": {"id": 12, "login": "acme", "type": "Organization"},
                                  "repository_selection": "selected",
                                  "permissions": {"metadata": "read"},
                                  "events": ["pull_request"]
                                }
                                """)));

        mockMvc.perform(get("/api/workspaces/{id}/ingest/status", wsId)
                        .with(oauth2Login().oauth2User(pmPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings").isArray())
                .andExpect(jsonPath("$.warnings[0]").value("MISSING_PERMISSIONS"))
                .andExpect(jsonPath("$.warnings[1]").value("MISSING_EVENTS"))
                .andExpect(jsonPath("$.warnings[2]").value("NO_WEBHOOK_EVENTS_RECEIVED"))
                .andExpect(jsonPath("$.warnings[3]").value("BACKFILL_REPO_ERRORS"));
    }

    @Test
    void backfillRecordsRepoErrorsAndCountsAndEmptyRepoCompletes() throws Exception {
        // 1) Repo errors: 403 -> REPO_FORBIDDEN, 404 -> REPO_NOT_FOUND, 409 -> REPO_EMPTY, plus healthy repo
        UUID wsId = createWorkspaceAndInstallation("ws-bf-err", 7201L, Instant.now());
        insertTrackedRepo(wsId, 8001L, "acme/forbidden");
        insertTrackedRepo(wsId, 8002L, "acme/notfound");
        insertTrackedRepo(wsId, 8003L, "acme/empty");
        insertTrackedRepo(wsId, 8004L, "acme/healthy");

        stubInstallationToken(7201L, "tok-7201");
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/acme/forbidden/pulls"))
                .willReturn(aResponse().withStatus(403).withHeader("X-RateLimit-Remaining", "4000")));
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/acme/notfound/pulls"))
                .willReturn(aResponse().withStatus(404).withHeader("X-RateLimit-Remaining", "4000")));
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/acme/empty/pulls"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "4000").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/acme/empty/commits"))
                .willReturn(aResponse().withStatus(409).withHeader("X-RateLimit-Remaining", "4000")
                        .withBody("{\"message\":\"Git Repository is empty.\"}")));

        stubEmptyRepoEndpoints("acme/healthy");

        JsonNode job1 = runBackfillAndAwait(wsId);
        assertThat(job1.get("status").asText()).isEqualTo("PARTIAL");
        JsonNode counts1 = job1.get("counts");
        assertThat(counts1.get("windowDays").asInt()).isEqualTo(30);
        assertThat(counts1.get("windowStart").asText()).isNotBlank();
        assertThat(counts1.get("apiCalls").asInt()).isGreaterThan(0);
        assertThat(counts1.get("reposProcessed").asInt()).isEqualTo(1);
        assertThat(counts1.get("repoErrors")).hasSize(3);
        assertThat(counts1.get("repoErrors").toString())
                .contains("REPO_FORBIDDEN")
                .contains("REPO_NOT_FOUND")
                .contains("REPO_EMPTY");

        // 2) Empty (0 PRs, 0 commits) healthy repo -> COMPLETED
        UUID wsEmptyOk = createWorkspaceAndInstallation("ws-bf-ok", 7202L, Instant.now());
        insertTrackedRepo(wsEmptyOk, 8010L, "acme/zero");
        stubInstallationToken(7202L, "tok-7202");
        stubEmptyRepoEndpoints("acme/zero");

        JsonNode job2 = runBackfillAndAwait(wsEmptyOk);
        assertThat(job2.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(job2.get("counts").get("reposProcessed").asInt()).isEqualTo(1);
        assertThat(job2.get("counts").get("repoErrors")).isEmpty();
        assertThat(job2.get("counts").get("apiCalls").asInt()).isGreaterThan(0);

        // 3) Installation unavailable (401 twice) -> FAILED with INSTALLATION_UNAVAILABLE
        UUID wsUnavail = createWorkspaceAndInstallation("ws-bf-unavail", 7203L, Instant.now());
        insertTrackedRepo(wsUnavail, 8020L, "acme/unavail");
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/7203/access_tokens"))
                .willReturn(aResponse().withStatus(401)));

        JsonNode job3 = runBackfillAndAwait(wsUnavail);
        assertThat(job3.get("status").asText()).isEqualTo("FAILED");
        assertThat(job3.get("errorCode").asText()).isEqualTo("INSTALLATION_UNAVAILABLE");
    }

    private void stubInstallationToken(long installationId, String token) {
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/" + installationId + "/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"" + token + "\",\"expires_at\":\""
                                + Instant.now().plus(1, ChronoUnit.HOURS) + "\"}")));
    }

    private void stubEmptyRepoEndpoints(String fullName) {
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/" + fullName + "/pulls"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "4000").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/" + fullName + "/commits"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "4000").withBody("[]")));
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/repos/" + fullName + "/issues"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "4000").withBody("[]")));
    }

    private JsonNode runBackfillAndAwait(UUID wsId) throws Exception {
        mockMvc.perform(post("/api/workspaces/{id}/github/backfill", wsId)
                        .with(oauth2Login().oauth2User(pmPrincipal))
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isAccepted());

        long deadline = System.currentTimeMillis() + 10_000L;
        while (System.currentTimeMillis() < deadline) {
            MvcResult res = mockMvc.perform(get("/api/workspaces/{id}/github/backfill", wsId)
                            .with(oauth2Login().oauth2User(pmPrincipal)))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
            String st = node.get("status").asText();
            if (!"RUNNING".equals(st)) {
                return node;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Timed out waiting for backfill job completion");
    }

    private UUID createWorkspaceAndInstallation(String slug, long installationId, Instant createdAt) {
        UUID wsId = UUID.randomUUID();
        UUID instId = UUID.randomUUID();
        Timestamp ts = Timestamp.from(createdAt);
        jdbcTemplate.update(
                "INSERT INTO workspace (id, name, created_by, created_at) VALUES (?, ?, ?, ?)",
                wsId, slug, pmPrincipal.getMemberId(), ts
        );
        jdbcTemplate.update(
                "INSERT INTO workspace_member (id, workspace_id, member_id, role, created_at) VALUES (?, ?, ?, 'PM', ?)",
                UUID.randomUUID(), wsId, pmPrincipal.getMemberId(), ts
        );
        jdbcTemplate.update("""
                INSERT INTO github_installation (id, workspace_id, installation_id, account_login, account_id,
                    account_type, repository_selection, status, connected_by, created_at, updated_at)
                VALUES (?, ?, ?, 'acme', 10, 'Organization', 'selected', 'ACTIVE', ?, ?, ?)
                """,
                instId, wsId, installationId, pmPrincipal.getMemberId(), ts, ts
        );
        return wsId;
    }

    private void insertTrackedRepo(UUID wsId, long githubRepoId, String fullName) {
        UUID instUuid = jdbcTemplate.queryForObject(
                "SELECT id FROM github_installation WHERE workspace_id = ?", UUID.class, wsId);
        Timestamp now = Timestamp.from(Instant.now());
        jdbcTemplate.update("""
                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name,
                    private, default_branch, tracked, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, false, 'main', true, ?, ?)
                """,
                UUID.randomUUID(), wsId, instUuid, githubRepoId, fullName, now, now
        );
    }
}
