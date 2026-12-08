package com.rollcall;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;

import com.github.tomakehurst.wiremock.client.WireMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.auth.RollCallPrincipal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class GitHubConnectionIntegrationTest {

        @Container
        static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
                        .withDatabaseName("rollcall_m2_test")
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
                registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", GitHubConnectionIntegrationTest::generateFakeBase64Pem);
                registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> "test-webhook-secret");
                registry.add("GITHUB_API_BASE_URL", WIREMOCK::baseUrl);
                registry.add("GITHUB_WEB_BASE_URL", WIREMOCK::baseUrl);
        }

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private MemberIdentityUpsertService upsertService;

        @Autowired
        private JdbcTemplate jdbcTemplate;

        @BeforeEach
        void resetWireMock() {
                WIREMOCK.resetAll();
        }

        @Test
        void installStateSecuritySingleUseExpiryMemberBindingRoleCheckAndHashOnly() throws Exception {
                RollCallPrincipal pm1 = upsertUser("80001", "gh-pm-1", "PM One");
                RollCallPrincipal pm2 = upsertUser("80002", "gh-pm-2", "PM Two");
                RollCallPrincipal otherUser = upsertUser("80003", "gh-other", "Other User");

                UUID wsId = createWorkspace(pm1, "Install State WS");

                // Create install URL
                String nonce = createInstallUrlNonce(pm1, wsId);

                // Assert raw nonce is NOT stored in DB (only 64-char SHA-256 hex)
                String storedHash = jdbcTemplate.queryForObject(
                                "SELECT state_hash FROM github_install_state WHERE workspace_id = ?::uuid ORDER BY created_at DESC LIMIT 1",
                                String.class,
                                wsId.toString());
                assertThat(storedHash).hasSize(64).isNotEqualTo(nonce);

                // 1. State bound to pm1 cannot be used by otherUser
                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(otherUser))
                                .param("installation_id", "1001")
                                .param("setup_action", "install")
                                .param("code", "code-1")
                                .param("state", nonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=error"));

                // 2. Successful callback consumes state once
                stubGitHubInstallSuccess(1001L, "acme", 99L, "Organization", "selected", "code-1", "user-tok-1");
                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm1))
                                .param("installation_id", "1001")
                                .param("setup_action", "install")
                                .param("code", "code-1")
                                .param("state", nonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=connected"));

                // 3. Second use of same state is rejected
                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm1))
                                .param("installation_id", "1001")
                                .param("setup_action", "install")
                                .param("code", "code-1")
                                .param("state", nonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=error"));

                // 4. Workspace already has installation -> POST install-url returns 409
                mockMvc.perform(post("/api/workspaces/{id}/github/install-url", wsId)
                                .with(oauth2Login().oauth2User(pm1))
                                .with(csrf()))
                                .andExpect(status().isConflict());

                // 5. Expired state is rejected
                UUID ws2 = createWorkspace(pm2, "Expired State WS");
                String expiredNonce = createInstallUrlNonce(pm2, ws2);
                jdbcTemplate.update(
                                "UPDATE github_install_state SET expires_at = ? WHERE workspace_id = ?::uuid",
                                java.sql.Timestamp.from(Instant.now().minus(1, ChronoUnit.MINUTES)),
                                ws2.toString());
                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm2))
                                .param("installation_id", "1002")
                                .param("setup_action", "install")
                                .param("code", "code-2")
                                .param("state", expiredNonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=error"));

                // 6. Member no longer PM at callback time is rejected
                UUID ws3 = createWorkspace(pm1, "Demoted PM WS");
                inviteAndAccept(pm1, ws3, "PM", pm2);
                String demotedNonce = createInstallUrlNonce(pm2, ws3);
                mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .patch("/api/workspaces/{id}/members/{memberId}", ws3, pm2.getMemberId())
                                .with(oauth2Login().oauth2User(pm1))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"DEVELOPER\"}"))
                                .andExpect(status().isOk());

                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm2))
                                .param("installation_id", "1003")
                                .param("setup_action", "install")
                                .param("code", "code-3")
                                .param("state", demotedNonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=error"));
        }

        @Test
        void crossTenantAttackCallbackWithUnownedInstallationIdIsRejected() throws Exception {
                RollCallPrincipal attackerPm = upsertUser("80004", "attacker-pm", "Attacker PM");
                UUID attackerWs = createWorkspace(attackerPm, "Attacker WS");
                String nonce = createInstallUrlNonce(attackerPm, attackerWs);

                // Attacker's /user/installations only lists 2001, NOT 9999
                stubGitHubInstallSuccess(2001L, "attacker-org", 201L, "Organization", "all", "atk-code", "atk-token");

                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(attackerPm))
                                .param("installation_id", "9999")
                                .param("setup_action", "install")
                                .param("code", "atk-code")
                                .param("state", nonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=error"));

                Integer count = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM github_installation WHERE workspace_id = ?::uuid",
                                Integer.class,
                                attackerWs.toString());
                assertThat(count).isZero();
        }

        @Test
        void oneInstallationCannotBeConnectedToTwoWorkspaces() throws Exception {
                RollCallPrincipal pm1 = upsertUser("80005", "shared-inst-pm1", "Shared PM 1");
                RollCallPrincipal pm2 = upsertUser("80006", "shared-inst-pm2", "Shared PM 2");
                UUID ws1 = createWorkspace(pm1, "First WS");
                UUID ws2 = createWorkspace(pm2, "Second WS");

                connectInstallation(pm1, ws1, 3001L, "acme-shared", "code-a");

                String nonce2 = createInstallUrlNonce(pm2, ws2);
                stubGitHubInstallSuccess(3001L, "acme-shared", 301L, "Organization", "selected", "code-b",
                                "user-tok-b");

                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm2))
                                .param("installation_id", "3001")
                                .param("setup_action", "install")
                                .param("code", "code-b")
                                .param("state", nonce2))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=error"));

                Integer ws2Count = jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM github_installation WHERE workspace_id = ?::uuid",
                                Integer.class,
                                ws2.toString());
                assertThat(ws2Count).isZero();
        }

        @Test
        void trackedReposValidationAtomicUpdateRoleAccessAndErrorMarking() throws Exception {
                RollCallPrincipal pm = upsertUser("80007", "repo-pm", "Repo PM");
                RollCallPrincipal dev = upsertUser("80008", "repo-dev", "Repo Dev");
                UUID wsId = createWorkspace(pm, "Repo Selection WS");
                inviteAndAccept(pm, wsId, "DEVELOPER", dev);
                connectInstallation(pm, wsId, 4001L, "acme-repos", "code-repos");

                // Stub installation token + two-page repo list
                WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/4001/access_tokens"))
                                .willReturn(aResponse()
                                                .withStatus(201)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("{\"token\":\"secret-inst-token\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));

                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse()
                                                .withStatus(200)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("""
                                                                {"repositories":[
                                                                  {"id":101,"full_name":"acme-repos/api","private":true,"default_branch":"main"},
                                                                  {"id":102,"full_name":"acme-repos/web","private":false,"default_branch":"main"},
                                                                  {"id":103,"full_name":"acme-repos/docs","private":false,"default_branch":"main"}
                                                                ]}
                                                                """)));

                // DEVELOPER gets 403 on PM-only endpoints
                mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsId)
                                .with(oauth2Login().oauth2User(dev)))
                                .andExpect(status().isForbidden());
                mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(dev)))
                                .andExpect(status().isForbidden());
                mockMvc.perform(put("/api/workspaces/{id}/github/repos/tracked", wsId)
                                .with(oauth2Login().oauth2User(dev))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"githubRepoIds\":[101]}"))
                                .andExpect(status().isForbidden());

                // Unknown repo ID -> 400
                mockMvc.perform(put("/api/workspaces/{id}/github/repos/tracked", wsId)
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"githubRepoIds\":[101, 999999]}"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

                // Track 101 and 102
                mockMvc.perform(put("/api/workspaces/{id}/github/repos/tracked", wsId)
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"githubRepoIds\":[101, 102]}"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(2));

                // Update tracked list to [103] -> untracks 101 and 102 atomically
                mockMvc.perform(put("/api/workspaces/{id}/github/repos/tracked", wsId)
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"githubRepoIds\":[103]}"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(1))
                                .andExpect(jsonPath("$[0].githubRepoId").value(103));

                // DEVELOPER can read tracked repos
                MvcResult devReposRes = mockMvc.perform(get("/api/workspaces/{id}/repos", wsId)
                                .with(oauth2Login().oauth2User(dev)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(1))
                                .andExpect(jsonPath("$[0].fullName").value("acme-repos/docs"))
                                .andReturn();
                assertThat(devReposRes.getResponse().getContentAsString()).doesNotContain("secret-inst-token");

                // Installation status never leaks token
                MvcResult statusRes = mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("ACTIVE"))
                                .andReturn();
                assertThat(statusRes.getResponse().getContentAsString()).doesNotContain("secret-inst-token");

                // GitHub 404 on installation marks status=ERROR,
                // last_error=INSTALLATION_UNAVAILABLE, no leaked body
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse().withStatus(404)
                                                .withBody("{\"message\":\"SECRET_GH_404_BODY\"}")));

                MvcResult errRes = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isBadGateway())
                                .andExpect(jsonPath("$.error").value("INSTALLATION_UNAVAILABLE"))
                                .andReturn();
                assertThat(errRes.getResponse().getContentAsString()).doesNotContain("SECRET_GH_404_BODY");

                mockMvc.perform(get("/api/workspaces/{id}/github/installation", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("ERROR"))
                                .andExpect(jsonPath("$.lastError").value("INSTALLATION_UNAVAILABLE"));

                // Disconnect removes installation + repos and returns reminder
                mockMvc.perform(delete("/api/workspaces/{id}/github/installation", wsId)
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("DISCONNECTED"))
                                .andExpect(jsonPath("$.message")
                                                .value(org.hamcrest.Matchers.containsString("uninstall")));

                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM github_repo WHERE workspace_id = ?::uuid",
                                Integer.class,
                                wsId.toString())).isZero();
        }

        @Test
        void concurrentCallbacksWithSameStateAllowOnlyOneSuccess() throws Exception {
                RollCallPrincipal pm = upsertUser("80009", "conc-cb-pm", "Conc CB PM");
                UUID wsId = createWorkspace(pm, "Concurrent Callback WS");
                String nonce = createInstallUrlNonce(pm, wsId);

                stubGitHubInstallSuccess(5001L, "acme-conc", 501L, "Organization", "all", "conc-code", "conc-user-tok");

                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                        Callable<String> cb = () -> {
                                ready.countDown();
                                start.await();
                                return mockMvc.perform(get("/api/github/install/callback")
                                                .with(oauth2Login().oauth2User(pm))
                                                .param("installation_id", "5001")
                                                .param("setup_action", "install")
                                                .param("code", "conc-code")
                                                .param("state", nonce))
                                                .andExpect(status().isFound())
                                                .andReturn().getResponse().getHeader("Location");
                        };
                        Future<String> f1 = pool.submit(cb);
                        Future<String> f2 = pool.submit(cb);
                        ready.await();
                        start.countDown();

                        List<String> locations = List.of(f1.get(), f2.get());
                        assertThat(locations).containsExactlyInAnyOrder(
                                        "https://rollcall.example.com/#/onboarding?github=connected",
                                        "https://rollcall.example.com/#/onboarding?github=error");
                }

                assertThat(jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM github_installation WHERE workspace_id = ?::uuid",
                                Integer.class,
                                wsId.toString())).isEqualTo(1);
        }

        @Test
        void gitHubErrorClassificationMarksErrorOnlyForPermanentInstallationFailures() throws Exception {
                RollCallPrincipal pm = upsertUser("80010", "err-cls-pm", "Error Class PM");
                UUID wsId = createWorkspace(pm, "Error Classification WS");
                connectInstallation(pm, wsId, 6001L, "acme-err", "code-err");

                WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/6001/access_tokens"))
                                .willReturn(aResponse()
                                                .withStatus(201)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("{\"token\":\"tok-6001\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));

                // 1. 403 + Retry-After -> 503 RATE_LIMITED, status remains ACTIVE
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse()
                                                .withStatus(403)
                                                .withHeader("Retry-After", "60")
                                                .withBody("{\"message\":\"SECRET_RATE_LIMIT_BODY_1\"}")));

                MvcResult r1 = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isServiceUnavailable())
                                .andExpect(jsonPath("$.error").value("RATE_LIMITED"))
                                .andReturn();
                assertThat(r1.getResponse().getContentAsString()).doesNotContain("SECRET_RATE_LIMIT_BODY_1");
                assertInstallationStatus(wsId, "ACTIVE", null);

                // 2. 403 + X-RateLimit-Remaining: 0 -> 503 RATE_LIMITED, status remains ACTIVE
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse()
                                                .withStatus(403)
                                                .withHeader("X-RateLimit-Remaining", "0")
                                                .withBody("{\"message\":\"SECRET_RATE_LIMIT_BODY_2\"}")));

                MvcResult r2 = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isServiceUnavailable())
                                .andExpect(jsonPath("$.error").value("RATE_LIMITED"))
                                .andReturn();
                assertThat(r2.getResponse().getContentAsString()).doesNotContain("SECRET_RATE_LIMIT_BODY_2");
                assertInstallationStatus(wsId, "ACTIVE", null);

                // 3. 429 -> 503 RATE_LIMITED, status remains ACTIVE
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse()
                                                .withStatus(429)
                                                .withBody("{\"message\":\"SECRET_429_BODY\"}")));

                MvcResult r3 = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isServiceUnavailable())
                                .andExpect(jsonPath("$.error").value("RATE_LIMITED"))
                                .andReturn();
                assertThat(r3.getResponse().getContentAsString()).doesNotContain("SECRET_429_BODY");
                assertInstallationStatus(wsId, "ACTIVE", null);

                // 4. 500 -> transient failure, status remains ACTIVE
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse()
                                                .withStatus(500)
                                                .withBody("{\"message\":\"SECRET_500_BODY\"}")));

                org.assertj.core.api.Assertions
                                .assertThatThrownBy(() -> mockMvc
                                                .perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                                                .with(oauth2Login().oauth2User(pm))))
                                .isInstanceOf(Exception.class);
                assertInstallationStatus(wsId, "ACTIVE", null);

                // 5. 401 that succeeds on retry -> 200, status remains ACTIVE
                WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/6001/access_tokens"))
                                .inScenario("401-retry-ok")
                                .whenScenarioStateIs("Started")
                                .willReturn(aResponse()
                                                .withStatus(201)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("{\"token\":\"tok-expired\",\"expires_at\":\"2099-01-01T00:00:00Z\"}"))
                                .willSetStateTo("refreshed"));
                WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/6001/access_tokens"))
                                .inScenario("401-retry-ok")
                                .whenScenarioStateIs("refreshed")
                                .willReturn(aResponse()
                                                .withStatus(201)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("{\"token\":\"tok-fresh\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));

        // 5. 401 that succeeds on retry -> 200, status remains ACTIVE (isolated installation 6002L)
        UUID wsIdRetry = createWorkspace(pm, "Error Classification Retry WS");
        connectInstallation(pm, wsIdRetry, 6002L, "acme-retry", "code-retry");

        // Warm token cache with token-A
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/6002/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"token-A\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer token-A"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"repositories\":[{\"id\":61,\"full_name\":\"acme-retry/one\",\"private\":true,\"default_branch\":\"main\"}]}")));
        mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsIdRetry)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk());

        // Now token-A returns 401, /access_tokens returns token-B, and token-B returns 200 on the single retry
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer token-A"))
                .willReturn(aResponse().withStatus(401).withBody("{\"message\":\"SECRET_401_ONCE\"}")));
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/6002/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"token-B\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer token-B"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"repositories\":[{\"id\":61,\"full_name\":\"acme-retry/one\",\"private\":true,\"default_branch\":\"main\"}]}")));

        mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsIdRetry)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        assertInstallationStatus(wsIdRetry, "ACTIVE", null);
        WIREMOCK.verify(2, WireMock.postRequestedFor(urlEqualTo("/app/installations/6002/access_tokens")));
        WIREMOCK.verify(2, WireMock.getRequestedFor(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer token-A")));
        WIREMOCK.verify(1, WireMock.getRequestedFor(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer token-B")));

        // 6. 401 that fails twice -> 502 INSTALLATION_UNAVAILABLE, status becomes ERROR
        WIREMOCK.stubFor(WireMock.post(urlEqualTo("/app/installations/6001/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"tok-bad\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));
        WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .willReturn(aResponse().withStatus(401).withBody("{\"message\":\"SECRET_401_TWICE\"}")));

                MvcResult r6 = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isBadGateway())
                                .andExpect(jsonPath("$.error").value("INSTALLATION_UNAVAILABLE"))
                                .andReturn();
                assertThat(r6.getResponse().getContentAsString()).doesNotContain("SECRET_401_TWICE");
                assertInstallationStatus(wsId, "ERROR", "INSTALLATION_UNAVAILABLE");

                // Reset status to ACTIVE for case 7
                resetInstallationActive(wsId);

                // 7. Plain 403 (suspended/revoked, no rate-limit headers) -> 502
                // INSTALLATION_UNAVAILABLE, status becomes ERROR
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse().withStatus(403)
                                                .withBody("{\"message\":\"SECRET_403_SUSPENDED\"}")));

                MvcResult r7 = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isBadGateway())
                                .andExpect(jsonPath("$.error").value("INSTALLATION_UNAVAILABLE"))
                                .andReturn();
                assertThat(r7.getResponse().getContentAsString()).doesNotContain("SECRET_403_SUSPENDED");
                assertInstallationStatus(wsId, "ERROR", "INSTALLATION_UNAVAILABLE");

                // Reset status to ACTIVE for case 8
                resetInstallationActive(wsId);

                // 8. Plain 404 -> 502 INSTALLATION_UNAVAILABLE, status becomes ERROR
                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                                .willReturn(aResponse().withStatus(404).withBody("{\"message\":\"SECRET_404_GONE\"}")));

                MvcResult r8 = mockMvc.perform(get("/api/workspaces/{id}/github/repos/available", wsId)
                                .with(oauth2Login().oauth2User(pm)))
                                .andExpect(status().isBadGateway())
                                .andExpect(jsonPath("$.error").value("INSTALLATION_UNAVAILABLE"))
                                .andReturn();
                assertThat(r8.getResponse().getContentAsString()).doesNotContain("SECRET_404_GONE");
                assertInstallationStatus(wsId, "ERROR", "INSTALLATION_UNAVAILABLE");
        }

        private void assertInstallationStatus(UUID wsId, String expectedStatus, String expectedError) {
                Map<String, Object> row = jdbcTemplate.queryForMap(
                                "SELECT status, last_error FROM github_installation WHERE workspace_id = ?::uuid",
                                wsId.toString());
                assertThat(row.get("status")).isEqualTo(expectedStatus);
                assertThat(row.get("last_error")).isEqualTo(expectedError);
        }

        private void resetInstallationActive(UUID wsId) {
                jdbcTemplate.update(
                                "UPDATE github_installation SET status = 'ACTIVE', last_error = NULL WHERE workspace_id = ?::uuid",
                                wsId.toString());
        }

        private RollCallPrincipal upsertUser(String externalId, String login, String name) {
                return upsertService.upsertGithubUser(externalId, login, name, null, login + "@acme.dev",
                                Map.of("id", externalId, "login", login));
        }

        private UUID createWorkspace(RollCallPrincipal pm, String name) throws Exception {
                MvcResult res = mockMvc.perform(post("/api/workspaces")
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf())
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
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"" + role + "\"}"))
                                .andExpect(status().isCreated())
                                .andReturn();
                String token = objectMapper.readTree(inv.getResponse().getContentAsString()).get("token").asText();
                mockMvc.perform(post("/api/invites/accept")
                                .with(oauth2Login().oauth2User(invitee))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"token\":\"" + token + "\"}"))
                                .andExpect(status().isOk());
        }

        private String createInstallUrlNonce(RollCallPrincipal pm, UUID wsId) throws Exception {
                MvcResult res = mockMvc.perform(post("/api/workspaces/{id}/github/install-url", wsId)
                                .with(oauth2Login().oauth2User(pm))
                                .with(csrf()))
                                .andExpect(status().isOk())
                                .andReturn();
                JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
                String url = node.get("url").asText();
                String query = URI.create(url).getQuery();
                return query.replace("state=", "");
        }

        private void connectInstallation(
                        RollCallPrincipal pm,
                        UUID wsId,
                        long installationId,
                        String accountLogin,
                        String code) throws Exception {
                String nonce = createInstallUrlNonce(pm, wsId);
                stubGitHubInstallSuccess(installationId, accountLogin, installationId * 10, "Organization", "selected",
                                code, "ut-" + code);
                mockMvc.perform(get("/api/github/install/callback")
                                .with(oauth2Login().oauth2User(pm))
                                .param("installation_id", String.valueOf(installationId))
                                .param("setup_action", "install")
                                .param("code", code)
                                .param("state", nonce))
                                .andExpect(status().isFound())
                                .andExpect(header().string("Location",
                                                "https://rollcall.example.com/#/onboarding?github=connected"));
        }

        private void stubGitHubInstallSuccess(
                        long installationId,
                        String accountLogin,
                        long accountId,
                        String accountType,
                        String repoSelection,
                        String code,
                        String userToken) {
                WIREMOCK.stubFor(WireMock.post(urlEqualTo("/login/oauth/access_token"))
                                .willReturn(aResponse()
                                                .withStatus(200)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("{\"access_token\":\"" + userToken + "\"}")));

                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/user/installations?per_page=100&page=1"))
                                .withHeader("Authorization", equalTo("Bearer " + userToken))
                                .willReturn(aResponse()
                                                .withStatus(200)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("""
                                                                {"installations":[
                                                                  {"id":%d,"account":{"id":%d,"login":"%s","type":"%s"},"repository_selection":"%s"}
                                                                ]}
                                                                """
                                                                .formatted(installationId, accountId, accountLogin,
                                                                                accountType, repoSelection))));

                WIREMOCK.stubFor(WireMock.get(urlEqualTo("/app/installations/" + installationId))
                                .willReturn(aResponse()
                                                .withStatus(200)
                                                .withHeader("Content-Type", "application/json")
                                                .withBody("""
                                                                {"id":%d,"account":{"id":%d,"login":"%s","type":"%s"},"repository_selection":"%s"}
                                                                """
                                                                .formatted(installationId, accountId, accountLogin,
                                                                                accountType, repoSelection))));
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
