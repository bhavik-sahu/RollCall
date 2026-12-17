package com.rollcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.auth.RollCallPrincipal;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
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
class FlagsAndDashboardIntegrationTest {

    static final Instant FIXED_NOW = Instant.parse("2026-12-16T12:00:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_m5_test")
            .withUsername("rollcall_test")
            .withPassword("rollcall_test");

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
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", FlagsAndDashboardIntegrationTest::generateFakeBase64Pem);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> "test-webhook-secret-m5");
    }

    @TestConfiguration
    static class FixedClockAndQueryCountConfig {
        static final AtomicInteger QUERY_COUNT = new AtomicInteger(0);
        static final ThreadLocal<Boolean> COUNTING = ThreadLocal.withInitial(() -> false);

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        }

        @Bean
        static BeanPostProcessor m5DataSourceCountingPostProcessor() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
                    if (bean instanceof DataSource ds && !(bean instanceof Proxy)) {
                        return Proxy.newProxyInstance(
                                DataSource.class.getClassLoader(),
                                new Class<?>[]{DataSource.class},
                                (proxy, method, args) -> {
                                    Object res = method.invoke(ds, args);
                                    if ("getConnection".equals(method.getName()) && res instanceof Connection conn) {
                                        return wrapConnection(conn);
                                    }
                                    return res;
                                }
                        );
                    }
                    return bean;
                }
            };
        }

        private static Connection wrapConnection(Connection conn) {
            return (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class},
                    (proxy, method, args) -> {
                        Object res = method.invoke(conn, args);
                        if (res instanceof PreparedStatement ps) {
                            return wrapStatement(ps, PreparedStatement.class);
                        }
                        if (res instanceof Statement st) {
                            return wrapStatement(st, Statement.class);
                        }
                        return res;
                    }
            );
        }

        private static <T extends Statement> T wrapStatement(T st, Class<T> iface) {
            return iface.cast(Proxy.newProxyInstance(
                    iface.getClassLoader(),
                    new Class<?>[]{iface},
                    (proxy, method, args) -> {
                        if (Boolean.TRUE.equals(COUNTING.get()) && method.getName().startsWith("execute")) {
                            QUERY_COUNT.incrementAndGet();
                        }
                        return method.invoke(st, args);
                    }
            ));
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberIdentityUpsertService upsertService;

    @BeforeEach
    void cleanDb() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE flag_dismissal, workspace_settings, job_lock, backfill_job, issue,
                    commit, check_run, pr_review, pull_request, webhook_event, github_repo,
                    github_install_state, github_installation, invite, workspace_member,
                    workspace, member_identity, member
                CASCADE
                """);
    }

    @Test
    void allSixRulesBoundariesExclusionsAndCiLatestPerName() throws Exception {
        RollCallPrincipal pm = upsertUser("11001", "m5-pm", "M5 PM");
        UUID ws = createWorkspace(pm, "M5 Rules WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 71001L, 81001L, "acme/rules", true);
        UUID untrackedRepo = seedRepo(ws, 71001L, 81002L, "acme/untracked", false);

        // 1. STALE_REVIEW: below (1d), exact (2d -> MEDIUM), 2x (4d -> HIGH)
        seedPr(ws, repo, 1001L, 1, "Fresh PR 1d", "open", false, 11001L, "m5-pm",
                "sha-1", 10, 5, FIXED_NOW.minus(1, ChronoUnit.DAYS), FIXED_NOW.minus(1, ChronoUnit.DAYS), null, null);
        UUID prStaleMed = seedPr(ws, repo, 1002L, 2, "Stale Exact 2d", "open", false, 11001L, "m5-pm",
                "sha-2", 10, 5, FIXED_NOW.minus(2, ChronoUnit.DAYS), FIXED_NOW.minus(2, ChronoUnit.DAYS), null, null);
        UUID prStaleHigh = seedPr(ws, repo, 1003L, 3, "Stale 2x 4d", "open", false, 11001L, "m5-pm",
                "sha-3", 10, 5, FIXED_NOW.minus(4, ChronoUnit.DAYS), FIXED_NOW.minus(4, ChronoUnit.DAYS), null, null);

        // Draft, merged, closed, bot, and untracked PRs must NEVER be flagged even if old/large/failing
        seedPr(ws, repo, 1004L, 4, "Draft Old Large", "open", true, 11001L, "m5-pm",
                "sha-4", 2000, 100, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(5, ChronoUnit.DAYS), null, null);
        seedPr(ws, repo, 1005L, 5, "Merged Old Large", "merged", false, 11001L, "m5-pm",
                "sha-5", 2000, 100, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW, FIXED_NOW);
        seedPr(ws, repo, 1006L, 6, "Closed Old Large", "closed", false, 11001L, "m5-pm",
                "sha-6", 2000, 100, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(5, ChronoUnit.DAYS), null, FIXED_NOW);
        seedPr(ws, repo, 1007L, 7, "Bot Old Large", "open", false, 9999L, "dependabot[bot]",
                "sha-7", 2000, 100, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(5, ChronoUnit.DAYS), null, null);
        seedPr(ws, untrackedRepo, 1008L, 8, "Untracked Old Large", "open", false, 11001L, "m5-pm",
                "sha-8", 2000, 100, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(5, ChronoUnit.DAYS), null, null);

        // 2. FAILING_CI: old failure superseded by later success is NOT failing; latest failure -> HIGH; pending -> not failing
        UUID prCiRecovered = seedPr(ws, repo, 1009L, 9, "CI Recovered", "open", false, 11001L, "m5-pm",
                "sha-ci-ok", 10, 5, FIXED_NOW.minus(12, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(ws, repo, 5001L, "sha-ci-ok", "ci/build", "completed", "failure", FIXED_NOW.minus(3, ChronoUnit.HOURS));
        seedCheckRun(ws, repo, 5002L, "sha-ci-ok", "ci/build", "completed", "success", FIXED_NOW.minus(1, ChronoUnit.HOURS));
        seedCheckRun(ws, repo, 5003L, "sha-ci-ok", "ci/lint", "in_progress", null, FIXED_NOW.minus(1, ChronoUnit.HOURS));

        UUID prCiFail = seedPr(ws, repo, 1010L, 10, "CI Failing", "open", false, 11001L, "m5-pm",
                "sha-ci-fail", 10, 5, FIXED_NOW.minus(12, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(ws, repo, 5004L, "sha-ci-fail", "ci/test", "completed", "failure", FIXED_NOW.minus(30, ChronoUnit.MINUTES));

        // 3. LARGE_PR: below (799), exact (800 -> LOW), 2x (1600 -> MEDIUM)
        seedPr(ws, repo, 1011L, 11, "Below 800", "open", false, 11001L, "m5-pm",
                "sha-11", 500, 299, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        UUID prLargeLow = seedPr(ws, repo, 1012L, 12, "Exact 800", "open", false, 11001L, "m5-pm",
                "sha-12", 500, 300, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        UUID prLargeMed = seedPr(ws, repo, 1013L, 13, "Double 1600", "open", false, 11001L, "m5-pm",
                "sha-13", 1000, 600, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);

        // 4. CHANGES_REQUESTED_STALE: below (2d), exact (3d -> MEDIUM); also give prCiRecovered & prLarge* reviews so they don't trigger STALE_REVIEW
        seedReview(ws, prCiRecovered, 6001L, 22001L, "rev-a", "APPROVED", FIXED_NOW.minus(2, ChronoUnit.HOURS));
        seedReview(ws, prCiFail, 6002L, 22001L, "rev-a", "APPROVED", FIXED_NOW.minus(2, ChronoUnit.HOURS));
        seedReview(ws, prLargeLow, 6003L, 22001L, "rev-a", "COMMENTED", FIXED_NOW.minus(2, ChronoUnit.HOURS));
        seedReview(ws, prLargeMed, 6004L, 22001L, "rev-a", "COMMENTED", FIXED_NOW.minus(2, ChronoUnit.HOURS));

        UUID prCrFresh = seedPr(ws, repo, 1014L, 14, "CR 2d", "open", false, 11001L, "m5-pm",
                "sha-14", 10, 5, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(2, ChronoUnit.DAYS), null, null);
        seedReview(ws, prCrFresh, 6005L, 22001L, "rev-a", "CHANGES_REQUESTED", FIXED_NOW.minus(2, ChronoUnit.DAYS));

        UUID prCrStale = seedPr(ws, repo, 1015L, 15, "CR 3d", "open", false, 11001L, "m5-pm",
                "sha-15", 10, 5, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(3, ChronoUnit.DAYS), null, null);
        seedReview(ws, prCrStale, 6006L, 22001L, "rev-a", "CHANGES_REQUESTED", FIXED_NOW.minus(3, ChronoUnit.DAYS));

        // 5. QUIET_CONTRIBUTOR: prior activity 40d ago only -> NOT flagged; 3d ago -> LOW; 1d ago -> NOT flagged
        seedCommit(ws, repo, "c-old-40d", 33001L, "very-old-dev", "Old Dev", "Old commit",
                FIXED_NOW.minus(40, ChronoUnit.DAYS), null);
        seedCommit(ws, repo, "c-quiet-3d", 33002L, "quiet-dev", "Quiet Dev", "Quiet commit",
                FIXED_NOW.minus(3, ChronoUnit.DAYS), null);

        // 6. REVIEW_BOTTLENECK: 6 out of 10 reviews by rev-a (60% >= 60%, total 10 >= 10) -> MEDIUM
        // (Already 6 reviews by rev-a above; add 4 reviews by rev-b to reach total 10)
        for (int i = 0; i < 4; i++) {
            seedReview(ws, prCrFresh, 6100L + i, 22002L, "rev-b", "COMMENTED", FIXED_NOW.minus(1, ChronoUnit.DAYS));
        }

        MvcResult res = mockMvc.perform(get("/api/workspaces/{id}/flags", ws)
                        .param("limit", "100")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andReturn();
        String body = res.getResponse().getContentAsString();
        assertThat(body).doesNotContain("idle").doesNotContain("not working").doesNotContain("@");

        JsonNode items = objectMapper.readTree(body).get("items");
        // Expected 8 flags:
        // HIGH: STALE_REVIEW(prStaleHigh), FAILING_CI(prCiFail)
        // MEDIUM: STALE_REVIEW(prStaleMed), LARGE_PR(prLargeMed), CHANGES_REQUESTED_STALE(prCrStale), REVIEW_BOTTLENECK(rev-a)
        // LOW: LARGE_PR(prLargeLow), QUIET_CONTRIBUTOR(quiet-dev)
        assertThat(items.size()).isEqualTo(8);
        assertFlag(items, "STALE_REVIEW", "pr:" + prStaleHigh, "HIGH");
        assertFlag(items, "STALE_REVIEW", "pr:" + prStaleMed, "MEDIUM");
        assertFlag(items, "FAILING_CI", "pr:" + prCiFail, "HIGH");
        assertFlag(items, "LARGE_PR", "pr:" + prLargeMed, "MEDIUM");
        assertFlag(items, "LARGE_PR", "pr:" + prLargeLow, "LOW");
        assertFlag(items, "CHANGES_REQUESTED_STALE", "pr:" + prCrStale, "MEDIUM");
        assertFlag(items, "QUIET_CONTRIBUTOR", "contributor:33002", "LOW");
        assertFlag(items, "REVIEW_BOTTLENECK", "contributor:22001", "MEDIUM");

        // Verify exact quiet wording
        JsonNode quietFlag = findFlag(items, "QUIET_CONTRIBUTOR", "contributor:33002");
        assertThat(quietFlag.get("detail").asText()).isEqualTo("No GitHub activity for 3 days");
    }

    @Test
    void dismissalUndismissalAndCrossWorkspace404() throws Exception {
        RollCallPrincipal pmA = upsertUser("12001", "m5-pm-a", "PM A");
        RollCallPrincipal pmB = upsertUser("12002", "m5-pm-b", "PM B");
        UUID wsA = createWorkspace(pmA, "Dismiss WS A");
        UUID wsB = createWorkspace(pmB, "Dismiss WS B");
        UUID repoA = seedInstallationAndRepo(pmA.getMemberId(), wsA, 72001L, 82001L, "acme/da", true);
        UUID repoB = seedInstallationAndRepo(pmB.getMemberId(), wsB, 72002L, 82002L, "acme/db", true);

        UUID prA = seedPr(wsA, repoA, 2001L, 1, "Stale PR A", "open", false, 12001L, "m5-pm-a",
                "sha-a", 10, 5, FIXED_NOW.minus(3, ChronoUnit.DAYS), FIXED_NOW.minus(3, ChronoUnit.DAYS), null, null);
        // Recent commit so m5-pm-a does not also trigger QUIET_CONTRIBUTOR
        seedCommit(wsA, repoA, "sha-a-recent", 12001L, "m5-pm-a", "PM A", "Recent work", FIXED_NOW.minus(1, ChronoUnit.HOURS), null);
        UUID prB = seedPr(wsB, repoB, 2002L, 2, "Stale PR B", "open", false, 12002L, "m5-pm-b",
                "sha-b", 10, 5, FIXED_NOW.minus(3, ChronoUnit.DAYS), FIXED_NOW.minus(3, ChronoUnit.DAYS), null, null);

        // Dismiss prA -> hidden by default, shown when includeDismissed=true
        String payload = "{\"rule\":\"STALE_REVIEW\",\"subjectKey\":\"pr:" + prA + "\"}";
        mockMvc.perform(post("/api/workspaces/{id}/flags/dismiss", wsA)
                        .with(oauth2Login().oauth2User(pmA)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isNoContent());
        // Idempotent second dismiss
        mockMvc.perform(post("/api/workspaces/{id}/flags/dismiss", wsA)
                        .with(oauth2Login().oauth2User(pmA)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/workspaces/{id}/flags", wsA).with(oauth2Login().oauth2User(pmA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mockMvc.perform(get("/api/workspaces/{id}/flags", wsA).param("includeDismissed", "true")
                        .with(oauth2Login().oauth2User(pmA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].dismissed").value(true));

        // Undismiss restores
        mockMvc.perform(delete("/api/workspaces/{id}/flags/dismiss", wsA)
                        .with(oauth2Login().oauth2User(pmA)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/workspaces/{id}/flags", wsA).with(oauth2Login().oauth2User(pmA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1));

        // Dismissing subject from workspace B or unknown subject returns identical 404 body
        String bodyB = mockMvc.perform(post("/api/workspaces/{id}/flags/dismiss", wsA)
                        .with(oauth2Login().oauth2User(pmA)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rule\":\"STALE_REVIEW\",\"subjectKey\":\"pr:" + prB + "\"}"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String bodyUnk = mockMvc.perform(post("/api/workspaces/{id}/flags/dismiss", wsA)
                        .with(oauth2Login().oauth2User(pmA)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rule\":\"STALE_REVIEW\",\"subjectKey\":\"pr:" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(bodyB).get("error")).isEqualTo(objectMapper.readTree(bodyUnk).get("error"));
        assertThat(objectMapper.readTree(bodyB).get("message")).isEqualTo(objectMapper.readTree(bodyUnk).get("message"));
    }

    @Test
    void tenancyRolesSettingsSummaryMathAndStandup() throws Exception {
        RollCallPrincipal pm = upsertUser("13001", "m5-pm2", "PM Two");
        RollCallPrincipal dev1 = upsertUser("13002", "m5-dev1", "Dev One");
        RollCallPrincipal dev2 = upsertUser("13003", "m5-dev2", "Dev Two");
        UUID ws = createWorkspace(pm, "M5 Summary WS");
        inviteAndAccept(pm, ws, "DEVELOPER", dev1);
        inviteAndAccept(pm, ws, "DEVELOPER", dev2);
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 73001L, 83001L, "acme/sum", true);

        // Settings defaults when no row exists
        mockMvc.perform(get("/api/workspaces/{id}/settings", ws).with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staleReviewDays").value(2))
                .andExpect(jsonPath("$.largePrLines").value(800));

        // DEVELOPER gets 403 on PATCH /settings & POST /flags/dismiss
        mockMvc.perform(patch("/api/workspaces/{id}/settings", ws)
                        .with(oauth2Login().oauth2User(dev1)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"staleReviewDays\":5}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/workspaces/{id}/flags/dismiss", ws)
                        .with(oauth2Login().oauth2User(dev1)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rule\":\"STALE_REVIEW\",\"subjectKey\":\"pr:" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());

        // Invalid settings return 400 and change nothing
        mockMvc.perform(patch("/api/workspaces/{id}/settings", ws)
                        .with(oauth2Login().oauth2User(pm)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"staleReviewDays\":0,\"largePrLines\":10}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/workspaces/{id}/settings", ws).with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staleReviewDays").value(2));

        // Hand-computed fixture for Summary Math & Standup:
        // Dev1 PR1: opened 3d ago, first review 2h later -> turnaround = 2.0h; merged 6h ago (shipped in 24h)
        UUID pr1 = seedPr(ws, repo, 3001L, 10, "Dev1 Shipped", "merged", false, 13002L, "m5-dev1",
                "sha-s1", 10, 5, FIXED_NOW.minus(3, ChronoUnit.DAYS), FIXED_NOW.minus(6, ChronoUnit.HOURS),
                FIXED_NOW.minus(6, ChronoUnit.HOURS), FIXED_NOW.minus(6, ChronoUnit.HOURS));
        seedReview(ws, pr1, 7001L, 13001L, "m5-pm2", "APPROVED", FIXED_NOW.minus(3, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS));

        // Dev1 PR2: opened 2d ago, first review 4h later -> turnaround = 4.0h; open & stale 2d (blocker + inProgress)
        UUID pr2 = seedPr(ws, repo, 3002L, 11, "Dev1 Open", "open", false, 13002L, "m5-dev1",
                "sha-s2", 10, 5, FIXED_NOW.minus(2, ChronoUnit.DAYS), FIXED_NOW.minus(2, ChronoUnit.DAYS), null, null);
        seedReview(ws, pr2, 7002L, 13001L, "m5-pm2", "COMMENTED", FIXED_NOW.minus(2, ChronoUnit.DAYS).plus(4, ChronoUnit.HOURS));

        // Dev2 PR3: opened 1d ago, first review 12h later -> turnaround = 12.0h; open, no update 3d? no, updated 4h ago (inProgress)
        UUID pr3 = seedPr(ws, repo, 3003L, 12, "Dev2 Open", "open", false, 13003L, "m5-dev2",
                "sha-s3", 10, 5, FIXED_NOW.minus(1, ChronoUnit.DAYS), FIXED_NOW.minus(4, ChronoUnit.HOURS), null, null);
        seedReview(ws, pr3, 7003L, 13001L, "m5-pm2", "APPROVED", FIXED_NOW.minus(12, ChronoUnit.HOURS));

        // Dev2 PR4: open stale 3d (no review -> waitingForReview=1, STALE_REVIEW blocker)
        seedPr(ws, repo, 3004L, 13, "Dev2 Stale Waiting", "open", false, 13003L, "m5-dev2",
                "sha-s4", 10, 5, FIXED_NOW.minus(3, ChronoUnit.DAYS), FIXED_NOW.minus(3, ChronoUnit.DAYS), null, null);

        // PM Summary over [FIXED_NOW - 7d, FIXED_NOW]:
        // Turnarounds for PR1(2h), PR2(4h), PR3(12h): sorted [2,4,12] -> median = 4.0, avg = 6.0
        // mergedInRange = 1, openPrs = 3, waitingForReview = 1
        // mergedPerDay length = 8 days (Dec 9 .. Dec 16 inclusive)
        MvcResult pmSum = mockMvc.perform(get("/api/workspaces/{id}/summary", ws)
                        .param("from", FIXED_NOW.minus(7, ChronoUnit.DAYS).toString())
                        .param("to", FIXED_NOW.toString())
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedInRange").value(1))
                .andExpect(jsonPath("$.openPrs").value(3))
                .andExpect(jsonPath("$.waitingForReview").value(1))
                .andExpect(jsonPath("$.medianReviewTurnaroundHours").value(4.0))
                .andExpect(jsonPath("$.averageReviewTurnaroundHours").value(6.0))
                .andExpect(jsonPath("$.mergedPerDay.length()").value(8))
                .andExpect(jsonPath("$.medianFirstReviewHoursPerDay.length()").value(8))
                .andReturn();
        JsonNode pmSumJson = objectMapper.readTree(pmSum.getResponse().getContentAsString());
        assertThat(pmSum.getResponse().getContentAsString()).doesNotContain("@");
        JsonNode sd = pmSumJson.get("statusDistribution");
        int distTotal = sd.get("open").asInt() + sd.get("inReview").asInt() + sd.get("approved").asInt()
                + sd.get("changesRequested").asInt() + sd.get("draft").asInt()
                + sd.get("merged").asInt() + sd.get("closed").asInt();
        assertThat(distTotal).isEqualTo(4);

        // DEVELOPER Summary: only Dev1's PR1(2h) and PR2(4h) -> median = 3.0, avg = 3.0, openPrs = 1, mergedInRange = 1
        mockMvc.perform(get("/api/workspaces/{id}/summary", ws)
                        .param("from", FIXED_NOW.minus(7, ChronoUnit.DAYS).toString())
                        .param("to", FIXED_NOW.toString())
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedInRange").value(1))
                .andExpect(jsonPath("$.openPrs").value(1))
                .andExpect(jsonPath("$.medianReviewTurnaroundHours").value(3.0))
                .andExpect(jsonPath("$.averageReviewTurnaroundHours").value(3.0))
                .andExpect(jsonPath("$.flagsBySeverity.HIGH").value(0));

        // Standup: PM sees both dev1 and dev2; DEVELOPER sees only dev1 (and blockers on stale PRs)
        MvcResult devStandup = mockMvc.perform(get("/api/workspaces/{id}/standup", ws)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repos[0].people.length()").value(1))
                .andExpect(jsonPath("$.repos[0].people[0].login").value("m5-dev1"))
                .andExpect(jsonPath("$.repos[0].people[0].shipped[0].pr.number").value(10))
                .andReturn();
        assertThat(devStandup.getResponse().getContentAsString()).doesNotContain("m5-dev2").doesNotContain("@");

        // Changing settings changes flag outcome on next request:
        // Set staleReviewDays = 5 -> PR4 (stale 3d) is no longer flagged!
        mockMvc.perform(patch("/api/workspaces/{id}/settings", ws)
                        .with(oauth2Login().oauth2User(pm)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"staleReviewDays\":5}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/workspaces/{id}/flags", ws)
                        .param("rule", "STALE_REVIEW")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void queryCountDoesNotGrowWithRowCount() throws Exception {
        RollCallPrincipal pm = upsertUser("14001", "m5-nplus1", "PM N+1");
        UUID ws = createWorkspace(pm, "M5 N+1 WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 74001L, 84001L, "acme/m5n", true);

        // Include an open stale PR in both the small and large batches so both execute the exact same O(1) batch queries
        seedPr(ws, repo, 888001L, 1, "Open Stale Seed", "open", false, 14001L, "m5-nplus1",
                "sha-seed-open", 10, 5, FIXED_NOW.minus(4, ChronoUnit.DAYS), FIXED_NOW.minus(4, ChronoUnit.DAYS), null, null);
        seedBatchPrsAndCommits(ws, repo, 5, 10, FIXED_NOW);
        int flags5 = measureQueries(() -> mockMvc.perform(get("/api/workspaces/{id}/flags", ws)
                .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));
        int sum5 = measureQueries(() -> mockMvc.perform(get("/api/workspaces/{id}/summary", ws)
                .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));
        int stand5 = measureQueries(() -> mockMvc.perform(get("/api/workspaces/{id}/standup", ws)
                .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));

        seedBatchPrsAndCommits(ws, repo, 45, 90, FIXED_NOW);
        int flags50 = measureQueries(() -> mockMvc.perform(get("/api/workspaces/{id}/flags", ws)
                .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));
        int sum50 = measureQueries(() -> mockMvc.perform(get("/api/workspaces/{id}/summary", ws)
                .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));
        int stand50 = measureQueries(() -> mockMvc.perform(get("/api/workspaces/{id}/standup", ws)
                .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));

        assertThat(flags50).isLessThanOrEqualTo(flags5);
        assertThat(sum50).isLessThanOrEqualTo(sum5);
        assertThat(stand50).isLessThanOrEqualTo(stand5);
    }

    @Test
    void performance5000Prs20000CommitsAndExplainAnalyzeBuffers() throws Exception {
        RollCallPrincipal pm = upsertUser("15001", "m5-perf", "PM Perf");
        UUID ws = createWorkspace(pm, "M5 Perf WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 75001L, 85001L, "acme/m5perf", true);

        seedBatchPrsAndCommits(ws, repo, 5_000, 20_000, FIXED_NOW);
        for (int w = 1; w <= 20; w++) {
            UUID otherWs = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO workspace (id, name, created_by, created_at) VALUES (?, ?, ?, ?)",
                    otherWs, "Other M5 WS " + w, pm.getMemberId(), Timestamp.from(FIXED_NOW));
            UUID otherRepo = seedInstallationAndRepo(pm.getMemberId(), otherWs, 76000L + w, 86000L + w, "other/m5-" + w, true);
            seedBatchPrsAndCommits(otherWs, otherRepo, 300, 600, FIXED_NOW);
        }

        jdbcTemplate.execute("ANALYZE pull_request");
        jdbcTemplate.execute("ANALYZE commit");
        jdbcTemplate.execute("ANALYZE pr_review");
        jdbcTemplate.execute("ANALYZE check_run");
        jdbcTemplate.execute("ANALYZE github_repo");
        jdbcTemplate.execute("ANALYZE workspace_settings");
        jdbcTemplate.execute("ANALYZE flag_dismissal");

        // Warm-up
        mockMvc.perform(get("/api/workspaces/{id}/flags", ws).with(oauth2Login().oauth2User(pm))).andExpect(status().isOk());
        mockMvc.perform(get("/api/workspaces/{id}/summary", ws).with(oauth2Login().oauth2User(pm))).andExpect(status().isOk());
        mockMvc.perform(get("/api/workspaces/{id}/standup", ws).with(oauth2Login().oauth2User(pm))).andExpect(status().isOk());

        long t0 = System.nanoTime();
        mockMvc.perform(get("/api/workspaces/{id}/flags", ws).with(oauth2Login().oauth2User(pm))).andExpect(status().isOk());
        long flagsMs = (System.nanoTime() - t0) / 1_000_000L;

        long t1 = System.nanoTime();
        mockMvc.perform(get("/api/workspaces/{id}/summary", ws).with(oauth2Login().oauth2User(pm))).andExpect(status().isOk());
        long summaryMs = (System.nanoTime() - t1) / 1_000_000L;

        long t2 = System.nanoTime();
        mockMvc.perform(get("/api/workspaces/{id}/standup", ws).with(oauth2Login().oauth2User(pm))).andExpect(status().isOk());
        long standupMs = (System.nanoTime() - t2) / 1_000_000L;

        assertThat(flagsMs).isLessThan(1_000L);
        assertThat(summaryMs).isLessThan(1_000L);
        assertThat(standupMs).isLessThan(1_000L);

        // Also seed pr_review and check_run across workspaces + ANALYZE so all 4 telemetry tables use index plans
        seedReviewsAndChecksForExplain(ws, repo, 500, FIXED_NOW);
        List<UUID> otherWsIds = jdbcTemplate.queryForList(
                "SELECT id FROM workspace WHERE id <> ?", UUID.class, ws);
        for (UUID ows : otherWsIds) {
            UUID orepo = jdbcTemplate.queryForObject(
                    "SELECT id FROM github_repo WHERE workspace_id = ? LIMIT 1", UUID.class, ows);
            seedReviewsAndChecksForExplain(ows, orepo, 100, FIXED_NOW);
        }
        jdbcTemplate.execute("ANALYZE pull_request");
        jdbcTemplate.execute("ANALYZE commit");
        jdbcTemplate.execute("ANALYZE pr_review");
        jdbcTemplate.execute("ANALYZE check_run");

        Timestamp fromTs = Timestamp.from(FIXED_NOW.minus(7, ChronoUnit.DAYS));
        Timestamp toTs = Timestamp.from(FIXED_NOW);
        Timestamp day1Ts = Timestamp.from(FIXED_NOW.minus(1, ChronoUnit.DAYS));
        Timestamp start30d = Timestamp.from(FIXED_NOW.minus(30, ChronoUnit.DAYS));
        Timestamp start14d = Timestamp.from(FIXED_NOW.minus(14, ChronoUnit.DAYS));

        UUID[] openPrIds = jdbcTemplate.queryForList(
                "SELECT id FROM pull_request WHERE workspace_id = ? AND state = 'open' AND draft = false LIMIT 50",
                UUID.class, ws).toArray(UUID[]::new);
        String[] openShas = jdbcTemplate.queryForList(
                "SELECT head_sha FROM pull_request WHERE workspace_id = ? AND state = 'open' AND draft = false LIMIT 50",
                String.class, ws).toArray(String[]::new);

        runAndAssertExplain("M5_FLAGS_OPEN_PRS", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title, p.updated_at_gh
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND r.tracked = true AND p.state = 'open' AND p.draft = false
                ORDER BY p.updated_at_gh ASC, p.id ASC
                """, ws);

        runAndAssertExplainArray("M5_FLAGS_LATEST_REVIEW", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT DISTINCT ON (pull_request_id) pull_request_id, state, submitted_at
                FROM pr_review
                WHERE workspace_id = ? AND pull_request_id = ANY(?)
                ORDER BY pull_request_id, submitted_at DESC, id DESC
                """, ws, "uuid", openPrIds);

        runAndAssertExplainArray("M5_FLAGS_LATEST_CHECKS", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT DISTINCT ON (repo_id, head_sha, name) repo_id, head_sha, name, status, conclusion, updated_at
                FROM check_run
                WHERE workspace_id = ? AND head_sha = ANY(?)
                ORDER BY repo_id, head_sha, name, updated_at DESC, id DESC
                """, ws, "text", openShas);

        runAndAssertExplain("M5_FLAGS_RECENT_CONTRIBUTORS", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT github_id, MAX(login) AS login, MAX(occurred_at) AS last_activity_at
                FROM (
                    SELECT p.author_github_id AS github_id, p.author_login AS login, p.updated_at_gh AS occurred_at
                    FROM pull_request p JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true AND p.author_github_id IS NOT NULL AND p.updated_at_gh BETWEEN ? AND ?
                    UNION ALL
                    SELECT c.author_github_id AS github_id, COALESCE(c.author_login, c.author_name) AS login, c.committed_at AS occurred_at
                    FROM commit c JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true AND c.author_github_id IS NOT NULL AND c.committed_at BETWEEN ? AND ?
                    UNION ALL
                    SELECT rv.reviewer_github_id AS github_id, rv.reviewer_login AS login, rv.submitted_at AS occurred_at
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true AND rv.reviewer_github_id IS NOT NULL AND rv.submitted_at BETWEEN ? AND ?
                ) act GROUP BY github_id
                """, ws, start30d, toTs, ws, start30d, toTs, ws, start30d, toTs);

        runAndAssertExplain("M5_FLAGS_WINDOW_REVIEWS", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT rv.reviewer_github_id AS github_id, MAX(rv.reviewer_login) AS login, COUNT(*) AS cnt, MIN(rv.submitted_at) AS earliest_at
                FROM pr_review rv
                JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE rv.workspace_id = ? AND r.tracked = true AND rv.reviewer_github_id IS NOT NULL
                  AND rv.reviewer_login NOT LIKE '%[bot]' AND rv.submitted_at BETWEEN ? AND ?
                GROUP BY rv.reviewer_github_id
                """, ws, start14d, toTs);

        runAndAssertExplain("M5_SUMMARY_KPI_AND_WAITING", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT COUNT(*) FILTER (WHERE p.merged_at BETWEEN ? AND ?) AS merged_in_range,
                       COUNT(*) FILTER (WHERE p.state = 'open') AS open_prs,
                       COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = false AND NOT EXISTS (
                           SELECT 1 FROM pr_review rv WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                       )) AS waiting_for_review
                FROM pull_request p JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND r.tracked = true
                """, fromTs, toTs, ws);

        runAndAssertExplain("M5_SUMMARY_TURNAROUND_LATERAL", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT p.created_at_gh, EXTRACT(EPOCH FROM (fr.first_review_at - p.created_at_gh)) / 3600.0 AS hours
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                JOIN LATERAL (
                    SELECT MIN(rv.submitted_at) AS first_review_at FROM pr_review rv
                    WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                ) fr ON fr.first_review_at IS NOT NULL
                WHERE p.workspace_id = ? AND r.tracked = true AND p.created_at_gh BETWEEN ? AND ?
                """, ws, fromTs, toTs);

        runAndAssertExplain("M5_SUMMARY_MERGED_PER_DAY", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT (p.merged_at AT TIME ZONE 'UTC')::date AS merged_day, COUNT(*) AS cnt
                FROM pull_request p JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND r.tracked = true AND p.merged_at BETWEEN ? AND ?
                GROUP BY (p.merged_at AT TIME ZONE 'UTC')::date
                """, ws, fromTs, toTs);

        runAndAssertExplain("M5_SUMMARY_STATUS_DIST", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT COUNT(*) FILTER (WHERE p.state = 'open' AND p.draft = false AND lr.latest_state IS NULL) AS open_cnt,
                       COUNT(*) FILTER (WHERE p.state = 'merged') AS merged_cnt
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                LEFT JOIN LATERAL (
                    SELECT rv.state AS latest_state FROM pr_review rv
                    WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id
                    ORDER BY rv.submitted_at DESC, rv.id DESC LIMIT 1
                ) lr ON true
                WHERE p.workspace_id = ? AND r.tracked = true
                  AND ((p.created_at_gh BETWEEN ? AND ?) OR (p.updated_at_gh BETWEEN ? AND ?)
                       OR (p.merged_at BETWEEN ? AND ?) OR (p.closed_at BETWEEN ? AND ?))
                """, ws, fromTs, toTs, fromTs, toTs, fromTs, toTs, fromTs, toTs);

        runAndAssertExplain("M5_STANDUP_PRS", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title
                FROM pull_request p JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND r.tracked = true
                  AND ((p.merged_at BETWEEN ? AND ?) OR (p.state = 'open' AND p.updated_at_gh BETWEEN ? AND ?))
                """, ws, day1Ts, toTs, day1Ts, toTs);

        runAndAssertExplainArray("M5_STANDUP_MISSING_BLOCKED_PRS", """
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title
                FROM pull_request p JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                WHERE p.workspace_id = ? AND p.id = ANY(?)
                """, ws, "uuid", openPrIds);
    }

    @Test
    void reviewBottleneckBoundariesAndBotExclusion() throws Exception {
        RollCallPrincipal pm = upsertUser("16001", "m5-bn-pm", "BN PM");
        UUID ws = createWorkspace(pm, "Bottleneck WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 76101L, 86101L, "acme/bn", true);
        UUID pr = seedPr(ws, repo, 4001L, 1, "BN PR", "open", false, 16001L, "m5-bn-pm",
                "sha-bn", 10, 5, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);

        // 1. 9 reviews total (< min 10) -> NOT flagged even if 100% by one reviewer
        for (int i = 1; i <= 9; i++) {
            seedReview(ws, pr, 8000L + i, 26001L, "rev-top", "COMMENTED", FIXED_NOW.minus(i, ChronoUnit.HOURS));
        }
        // Also add 5 bot reviews (must be excluded from counts, so human total stays 9 < 10)
        for (int i = 1; i <= 5; i++) {
            seedReview(ws, pr, 8100L + i, 26999L, "coderabbitai[bot]", "COMMENTED", FIXED_NOW.minus(i, ChronoUnit.HOURS));
        }
        mockMvc.perform(get("/api/workspaces/{id}/flags", ws).param("rule", "REVIEW_BOTTLENECK")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        // 2. Add 11 human reviews by others (total = 20; rev-top has 9/20 = 45%, then add 2 more -> 11/22 = 50% < 60%)
        // Better: make total 100? Simpler: 5 human reviews by others -> total 14? Wait: let's test 59% vs 60%!
        // Currently rev-top has 9. Add 10 by rev-other -> total = 19, rev-top = 9/19 = 47.4%;
        // Add 50 by rev-top (59) and 41 by rev-other (total 100) -> 59/100 = 59% (< 60%) -> NOT flagged!
        for (int i = 1; i <= 50; i++) {
            seedReview(ws, pr, 8200L + i, 26001L, "rev-top", "COMMENTED", FIXED_NOW.minus(2, ChronoUnit.HOURS));
        }
        for (int i = 1; i <= 41; i++) {
            seedReview(ws, pr, 8300L + i, 26002L, "rev-other", "COMMENTED", FIXED_NOW.minus(2, ChronoUnit.HOURS));
        }
        mockMvc.perform(get("/api/workspaces/{id}/flags", ws).param("rule", "REVIEW_BOTTLENECK")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        // 3. Add 1 more by rev-top? Wait: 60/101 = 59.4%; delete 1 from rev-other -> 59/99 = 59.59%, add 1 by rev-top -> 60/100 = 60% exact!
        jdbcTemplate.update("DELETE FROM pr_review WHERE workspace_id = ? AND github_review_id = 8341", ws);
        seedReview(ws, pr, 8400L, 26001L, "rev-top", "COMMENTED", FIXED_NOW.minus(2, ChronoUnit.HOURS));
        mockMvc.perform(get("/api/workspaces/{id}/flags", ws).param("rule", "REVIEW_BOTTLENECK")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].subject.key").value("contributor:26001"));
    }

    @Test
    void failingCiConclusionsRecoveryPendingAndNone() throws Exception {
        RollCallPrincipal pm = upsertUser("16002", "m5-ci-pm", "CI PM");
        UUID ws = createWorkspace(pm, "CI Rules WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 76102L, 86102L, "acme/ci", true);

        UUID prTimeout = seedPr(ws, repo, 4101L, 1, "CI Timeout", "open", false, 16002L, "m5-ci-pm",
                "sha-to", 10, 5, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(ws, repo, 9101L, "sha-to", "ci/e2e", "completed", "timed_out", FIXED_NOW.minus(10, ChronoUnit.MINUTES));

        UUID prCancel = seedPr(ws, repo, 4102L, 2, "CI Cancelled", "open", false, 16002L, "m5-ci-pm",
                "sha-ca", 10, 5, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(ws, repo, 9102L, "sha-ca", "ci/e2e", "completed", "cancelled", FIXED_NOW.minus(10, ChronoUnit.MINUTES));

        UUID prRecovered = seedPr(ws, repo, 4103L, 3, "CI Recovered", "open", false, 16002L, "m5-ci-pm",
                "sha-rec", 10, 5, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(ws, repo, 9103L, "sha-rec", "ci/unit", "completed", "failure", FIXED_NOW.minus(30, ChronoUnit.MINUTES));
        seedCheckRun(ws, repo, 9104L, "sha-rec", "ci/unit", "completed", "success", FIXED_NOW.minus(5, ChronoUnit.MINUTES));

        UUID prPending = seedPr(ws, repo, 4104L, 4, "CI Pending", "open", false, 16002L, "m5-ci-pm",
                "sha-pend", 10, 5, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(ws, repo, 9105L, "sha-pend", "ci/a", "in_progress", null, FIXED_NOW.minus(5, ChronoUnit.MINUTES));
        seedCheckRun(ws, repo, 9106L, "sha-pend", "ci/b", "queued", null, FIXED_NOW.minus(5, ChronoUnit.MINUTES));
        seedCheckRun(ws, repo, 9107L, "sha-pend", "ci/c", "pending", null, FIXED_NOW.minus(5, ChronoUnit.MINUTES));

        UUID prNone = seedPr(ws, repo, 4105L, 5, "CI None", "open", false, 16002L, "m5-ci-pm",
                "sha-none", 10, 5, FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.minus(1, ChronoUnit.HOURS), null, null);

        MvcResult flagsRes = mockMvc.perform(get("/api/workspaces/{id}/flags", ws).param("rule", "FAILING_CI")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(flagsRes.getResponse().getContentAsString()).get("items");
        assertThat(items.size()).isEqualTo(2);
        assertFlag(items, "FAILING_CI", "pr:" + prTimeout, "HIGH");
        assertFlag(items, "FAILING_CI", "pr:" + prCancel, "HIGH");

        mockMvc.perform(get("/api/workspaces/{id}/pull-requests/{prId}", ws, prNone)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ciStatus").value("NONE"));
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests/{prId}", ws, prRecovered)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ciStatus").value("PASSING"));
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests/{prId}", ws, prPending)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ciStatus").value("PENDING"));
    }

    @Test
    void quietContributorBoundariesAndPriorWindow() throws Exception {
        RollCallPrincipal pm = upsertUser("16003", "m5-q-pm", "Quiet PM");
        UUID ws = createWorkspace(pm, "Quiet WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 76103L, 86103L, "acme/quiet", true);

        // 2 days ago (< quiet_days 3) -> NOT flagged
        seedCommit(ws, repo, "qc-2d", 36001L, "dev-active-2d", "Dev 2d", "Recent commit", FIXED_NOW.minus(2, ChronoUnit.DAYS), null);
        // Exactly 3 days ago (== quiet_days 3) -> FLAGGED
        seedCommit(ws, repo, "qc-3d", 36002L, "dev-quiet-3d", "Dev 3d", "Quiet commit", FIXED_NOW.minus(3, ChronoUnit.DAYS), null);
        // 35 days ago (outside prior 30d window) -> NEVER flagged
        seedCommit(ws, repo, "qc-35d", 36003L, "dev-old-35d", "Dev 35d", "Old commit", FIXED_NOW.minus(35, ChronoUnit.DAYS), null);

        MvcResult res = mockMvc.perform(get("/api/workspaces/{id}/flags", ws).param("rule", "QUIET_CONTRIBUTOR")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode items = objectMapper.readTree(res.getResponse().getContentAsString()).get("items");
        assertThat(items.size()).isEqualTo(1);
        assertFlag(items, "QUIET_CONTRIBUTOR", "contributor:36002", "LOW");
    }

    @Test
    void clockControlsAgeDaysAndDaysSinceLastActivity() throws Exception {
        RollCallPrincipal pm = upsertUser("16004", "m5-clk-pm", "Clock PM");
        UUID ws = createWorkspace(pm, "Clock WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 76104L, 86104L, "acme/clock", true);

        seedPr(ws, repo, 4201L, 1, "Open 5d ago", "open", false, 16004L, "m5-clk-pm",
                "sha-clk", 10, 5, FIXED_NOW.minus(5, ChronoUnit.DAYS), FIXED_NOW.minus(4, ChronoUnit.DAYS), null, null);

        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws).with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].ageDays").value(5));

        mockMvc.perform(get("/api/workspaces/{id}/team", ws).with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].daysSinceLastActivity").value(4));
    }

    @Test
    void staleReviewExcludesPrWithApprovedReviewEvenAfterFiveDays() throws Exception {
        RollCallPrincipal pm = upsertUser("16005", "m5-sr-pm", "SR PM");
        UUID ws = createWorkspace(pm, "SR Guard WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 76105L, 86105L, "acme/sr", true);

        UUID prApproved = seedPr(ws, repo, 4301L, 1, "Approved 5d ago", "open", false, 16005L, "m5-sr-pm",
                "sha-sr", 10, 5, FIXED_NOW.minus(6, ChronoUnit.DAYS), FIXED_NOW.minus(5, ChronoUnit.DAYS), null, null);
        seedReview(ws, prApproved, 9301L, 26005L, "rev-ok", "APPROVED", FIXED_NOW.minus(5, ChronoUnit.DAYS));

        mockMvc.perform(get("/api/workspaces/{id}/flags", ws).param("rule", "STALE_REVIEW")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    private void seedReviewsAndChecksForExplain(UUID ws, UUID repo, int count, Instant now) {
        List<UUID> prIds = jdbcTemplate.queryForList(
                "SELECT id FROM pull_request WHERE workspace_id = ? LIMIT ?", UUID.class, ws, count);
        if (prIds.isEmpty()) {
            return;
        }
        List<Object[]> revBatch = new ArrayList<>(count);
        List<Object[]> crBatch = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            UUID prId = prIds.get(i % prIds.size());
            Timestamp ts = Timestamp.from(now.minus(i % 20, ChronoUnit.DAYS));
            revBatch.add(new Object[]{
                    UUID.randomUUID(), ws, prId, 980_000_000L + Math.abs(ws.hashCode()) * 10_000L + i,
                    20_000L + (i % 10), "rev-" + (i % 10), "COMMENTED", ts
            });
            crBatch.add(new Object[]{
                    UUID.randomUUID(), ws, repo, 990_000_000L + Math.abs(ws.hashCode()) * 10_000L + i,
                    "sha-m5-" + ((i % prIds.size()) + 1), "ci/test", "completed", "success", ts
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO pr_review (id, workspace_id, pull_request_id, github_review_id, reviewer_github_id, reviewer_login, state, submitted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, revBatch);
        jdbcTemplate.batchUpdate("""
                INSERT INTO check_run (id, workspace_id, repo_id, github_check_run_id, head_sha, name, status, conclusion, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, crBatch);
    }

    private void runAndAssertExplain(String label, String sql, Object... args) {
        List<String> lines = jdbcTemplate.queryForList(sql, String.class, args);
        System.out.println("=== EXPLAIN_" + label + " ===");
        lines.forEach(System.out::println);
        assertNoLargeSeqScan(label, lines);
    }

    private void runAndAssertExplainArray(String label, String sql, UUID ws, String sqlType, Object[] arr) {
        List<String> lines = new ArrayList<>();
        jdbcTemplate.query(
                (Connection con) -> {
                    var ps = con.prepareStatement(sql);
                    ps.setObject(1, ws);
                    ps.setArray(2, con.createArrayOf(sqlType, arr));
                    return ps;
                },
                rs -> {
                    lines.add(rs.getString(1));
                }
        );
        System.out.println("=== EXPLAIN_" + label + " ===");
        lines.forEach(System.out::println);
        assertNoLargeSeqScan(label, lines);
    }

    private static void assertNoLargeSeqScan(String label, List<String> planLines) {
        String plan = String.join("\n", planLines);
        assertThat(plan)
                .as("Query plan %s must not Seq Scan pull_request, commit, pr_review, or check_run", label)
                .doesNotContain("Seq Scan on pull_request")
                .doesNotContain("Seq Scan on commit")
                .doesNotContain("Seq Scan on pr_review")
                .doesNotContain("Seq Scan on check_run");
    }

    private static void assertFlag(JsonNode items, String rule, String key, String expectedSeverity) {
        JsonNode found = findFlag(items, rule, key);
        assertThat(found.get("severity").asText()).isEqualTo(expectedSeverity);
    }

    private static JsonNode findFlag(JsonNode items, String rule, String key) {
        for (JsonNode n : items) {
            if (n.get("rule").asText().equals(rule) && n.get("subject").get("key").asText().equals(key)) {
                return n;
            }
        }
        throw new AssertionError("Missing flag " + rule + " for " + key);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private int measureQueries(ThrowingRunnable action) throws Exception {
        FixedClockAndQueryCountConfig.QUERY_COUNT.set(0);
        FixedClockAndQueryCountConfig.COUNTING.set(true);
        try {
            action.run();
            return FixedClockAndQueryCountConfig.QUERY_COUNT.get();
        } finally {
            FixedClockAndQueryCountConfig.COUNTING.set(false);
        }
    }

    private void seedBatchPrsAndCommits(UUID ws, UUID repo, int prCount, int commitCount, Instant now) {
        Integer existingPrs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pull_request WHERE workspace_id = ?::uuid", Integer.class, ws.toString());
        int offset = existingPrs != null ? existingPrs : 0;

        List<Object[]> prBatch = new ArrayList<>(prCount);
        for (int i = 1; i <= prCount; i++) {
            int n = offset + i;
            Timestamp ts = Timestamp.from(now.minus(n % 60, ChronoUnit.DAYS).minusSeconds(n % 3600));
            long authorId = 10_000L + (n % 30);
            String state = (n % 3 == 0) ? "merged" : (n % 25 == 0 ? "open" : "closed");
            prBatch.add(new Object[]{
                    UUID.randomUUID(), ws, repo, 950_000L + n, n, "Perf M5 PR " + n,
                    state, false, authorId, "dev-" + (n % 30),
                    "main", "feat/" + n, "sha-m5-" + n, 10, 2, 1,
                    ts, ts, ("closed".equals(state) ? ts : null), ("merged".equals(state) ? ts : null), null, ts, ts
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO pull_request (
                    id, workspace_id, repo_id, github_pr_id, number, title, state, draft,
                    author_github_id, author_login, base_ref, head_ref, head_sha,
                    additions, deletions, changed_files,
                    created_at_gh, updated_at_gh, closed_at, merged_at, merged_by_login, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, prBatch);

        Integer existingCommits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM commit WHERE workspace_id = ?::uuid", Integer.class, ws.toString());
        int cOffset = existingCommits != null ? existingCommits : 0;
        List<Object[]> commitBatch = new ArrayList<>(commitCount);
        for (int i = 1; i <= commitCount; i++) {
            int n = cOffset + i;
            Timestamp ts = Timestamp.from(now.minus(n % 60, ChronoUnit.DAYS).minusSeconds(n % 3600));
            long authorId = 10_000L + (n % 30);
            commitBatch.add(new Object[]{
                    UUID.randomUUID(), ws, repo, "m5-commit-sha-" + n, authorId, "dev-" + (n % 30),
                    "Dev " + (n % 30), "M5 Commit " + n, ts, null, "main"
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO commit (
                    id, workspace_id, repo_id, sha, author_github_id, author_login, author_name,
                    message_subject, committed_at, pull_request_id, branch
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, commitBatch);
    }

    private RollCallPrincipal upsertUser(String externalId, String login, String name) {
        return upsertService.upsertGithubUser(externalId, login, name, "https://avatars.example/" + login + ".png",
                login + "@acme.dev", Map.of("id", externalId, "login", login));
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

    private void inviteAndAccept(RollCallPrincipal pm, UUID wsId, String role, RollCallPrincipal invitee) throws Exception {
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

    private UUID seedInstallationAndRepo(UUID connectedBy, UUID wsId, long installationId, long ghRepoId, String fullName, boolean tracked) {
        UUID instRowId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO github_installation (
                    id, workspace_id, installation_id, account_login, account_id, account_type,
                    repository_selection, status, connected_by
                ) VALUES (?, ?, ?, 'acme', 1, 'Organization', 'selected', 'ACTIVE', ?)
                """, instRowId, wsId, installationId, connectedBy);
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name, private, default_branch, tracked)
                VALUES (?, ?, ?, ?, ?, true, 'main', ?)
                """, id, wsId, instRowId, ghRepoId, fullName, tracked);
        return id;
    }

    private UUID seedRepo(UUID wsId, long installationId, long ghRepoId, String fullName, boolean tracked) {
        UUID instRowId = jdbcTemplate.queryForObject(
                "SELECT id FROM github_installation WHERE workspace_id = ? AND installation_id = ?",
                UUID.class, wsId, installationId);
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name, private, default_branch, tracked)
                VALUES (?, ?, ?, ?, ?, true, 'main', ?)
                """, id, wsId, instRowId, ghRepoId, fullName, tracked);
        return id;
    }

    private UUID seedPr(UUID wsId, UUID repoId, long ghPrId, int number, String title, String state, boolean draft,
                        long authorId, String authorLogin, String headSha, int additions, int deletions,
                        Instant createdAt, Instant updatedAt, Instant mergedAt, Instant closedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO pull_request (
                    id, workspace_id, repo_id, github_pr_id, number, title, state, draft,
                    author_github_id, author_login, base_ref, head_ref, head_sha,
                    additions, deletions, changed_files,
                    created_at_gh, updated_at_gh, merged_at, closed_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'main', 'feat/x', ?, ?, ?, 1, ?, ?, ?, ?, ?, ?)
                """, id, wsId, repoId, ghPrId, number, title, state, draft,
                authorId, authorLogin, headSha, additions, deletions,
                Timestamp.from(createdAt), Timestamp.from(updatedAt),
                mergedAt != null ? Timestamp.from(mergedAt) : null,
                closedAt != null ? Timestamp.from(closedAt) : null,
                Timestamp.from(createdAt), Timestamp.from(updatedAt));
        return id;
    }

    private void seedReview(UUID wsId, UUID prId, long ghRevId, long reviewerId, String reviewerLogin, String state, Instant submittedAt) {
        jdbcTemplate.update("""
                INSERT INTO pr_review (id, workspace_id, pull_request_id, github_review_id, reviewer_github_id, reviewer_login, state, submitted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), wsId, prId, ghRevId, reviewerId, reviewerLogin, state, Timestamp.from(submittedAt));
    }

    private void seedCommit(UUID wsId, UUID repoId, String sha, long authorId, String authorLogin, String authorName,
                            String subject, Instant committedAt, UUID prId) {
        jdbcTemplate.update("""
                INSERT INTO commit (id, workspace_id, repo_id, sha, author_github_id, author_login, author_name, message_subject, committed_at, pull_request_id, branch)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'main')
                """, UUID.randomUUID(), wsId, repoId, sha, authorId, authorLogin, authorName, subject, Timestamp.from(committedAt), prId);
    }

    private void seedCheckRun(UUID wsId, UUID repoId, long ghCrId, String headSha, String name, String status, String conclusion, Instant updatedAt) {
        jdbcTemplate.update("""
                INSERT INTO check_run (id, workspace_id, repo_id, github_check_run_id, head_sha, name, status, conclusion, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), wsId, repoId, ghCrId, headSha, name, status, conclusion, Timestamp.from(updatedAt));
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
