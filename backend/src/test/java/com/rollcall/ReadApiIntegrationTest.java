package com.rollcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
class ReadApiIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_m4_test")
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
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", ReadApiIntegrationTest::generateFakeBase64Pem);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> "test-webhook-secret-m4");
    }

    @TestConfiguration
    static class QueryCountingConfig {
        static final AtomicInteger QUERY_COUNT = new AtomicInteger(0);
        static final ThreadLocal<Boolean> COUNTING = ThreadLocal.withInitial(() -> false);

        @Bean
        static BeanPostProcessor dataSourceCountingPostProcessor() {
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
                TRUNCATE TABLE job_lock, backfill_job, issue, commit, check_run, pr_review, pull_request,
                    webhook_event, github_repo, github_install_state, github_installation,
                    invite, workspace_member, workspace, member_identity, member
                CASCADE
                """);
    }

    @Test
    void roleVisibilityTenancyRepoScopeAndNoEmails() throws Exception {
        RollCallPrincipal pm = upsertUser("1001", "pm-lead", "PM Lead");
        RollCallPrincipal dev1 = upsertUser("1002", "dev-one", "Dev One");
        RollCallPrincipal dev2 = upsertUser("1003", "dev-two", "Dev Two");
        RollCallPrincipal otherWsPm = upsertUser("1004", "other-ws-pm", "Other WS PM");

        UUID wsA = createWorkspace(pm, "WS A");
        inviteAndAccept(pm, wsA, "DEVELOPER", dev1);
        inviteAndAccept(pm, wsA, "DEVELOPER", dev2);
        UUID wsB = createWorkspace(otherWsPm, "WS B");

        UUID repoA1 = seedInstallationAndRepo(pm.getMemberId(), wsA, 51001L, 61001L, "acme/api", true);
        UUID repoA2 = seedRepo(wsA, 51001L, 61002L, "acme/web", true);
        UUID repoAUntracked = seedRepo(wsA, 51001L, 61003L, "acme/untracked", false);
        UUID repoB = seedInstallationAndRepo(otherWsPm.getMemberId(), wsB, 52001L, 62001L, "other/repo", true);

        Instant now = Instant.now();
        // Dev1 PR in repoA1 (open, failing CI, approved by external contributor 2001)
        UUID prDev1 = seedPr(wsA, repoA1, 7001L, 101, "Dev1 PR", "open", false, 1002L, "dev-one",
                "feat/one", "sha-dev1", now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.HOURS), null, null);
        seedCheckRun(wsA, repoA1, 8001L, "sha-dev1", "ci/test", "completed", "failure", now);
        seedCommit(wsA, repoA1, "sha-dev1-c1", 1002L, "dev-one", "Dev One", "Initial commit", now.minus(2, ChronoUnit.HOURS), prDev1);

        // Dev2 PR in repoA1 (draft)
        UUID prDev2 = seedPr(wsA, repoA1, 7002L, 102, "Dev2 Draft PR", "open", true, 1003L, "dev-two",
                "feat/two", "sha-dev2", now.minus(1, ChronoUnit.DAYS), now.minus(2, ChronoUnit.HOURS), null, null);

        // Cross-repo reviewer: external contributor 2001 reviews in repoA2 ONLY (never authored anything)
        UUID prInRepoA2 = seedPr(wsA, repoA2, 7003L, 201, "Web PR", "open", false, 1002L, "dev-one",
                "feat/web", "sha-web1", now.minus(1, ChronoUnit.DAYS), now.minus(3, ChronoUnit.HOURS), null, null);
        seedReview(wsA, prInRepoA2, 9001L, 2001L, "ext-reviewer", "APPROVED", now.minus(30, ChronoUnit.MINUTES));

        // Bot PR & review (must be excluded from /team, /activity, /repos/summary contributors)
        UUID botPr = seedPr(wsA, repoA1, 7004L, 103, "Bump deps", "open", false, 9999L, "dependabot[bot]",
                "deps/bump", "sha-bot", now.minus(1, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), null, null);
        seedReview(wsA, botPr, 9002L, 9998L, "codecov[bot]", "COMMENTED", now.minus(30, ChronoUnit.MINUTES));

        // Untracked repo PR + Workspace B PR (must never appear in WS A)
        UUID prUntracked = seedPr(wsA, repoAUntracked, 7005L, 301, "Secret Untracked", "open", false, 1002L, "dev-one",
                "feat/secret", "sha-untr", now.minus(1, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), null, null);
        seedPr(wsB, repoB, 7006L, 401, "WS B PR", "open", false, 1004L, "other-ws-pm",
                "feat/wsb", "sha-wsb", now.minus(1, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), null, null);

        // 1. PM sees all tracked PRs in WS A (4 PRs), excludes untracked & WS B
        MvcResult pmPrList = mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andReturn();
        String pmPrBody = pmPrList.getResponse().getContentAsString();
        assertThat(pmPrBody).doesNotContain("Secret Untracked").doesNotContain("WS B PR").doesNotContain("@");

        // 2. DEVELOPER sees ONLY own PRs (prDev1, prInRepoA2 -> 2 PRs), never Dev2's
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));

        // DEVELOPER filtering to another author gets 404 (not empty list, not 403)
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .param("author", "dev-two")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // DEVELOPER can filter /pull-requests and /activity by their own login or numeric id
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .param("author", "dev-one")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .param("author", "1002")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));

        // DEVELOPER filtering /activity?author=<other> gets identical 404 body as unknown contributor
        String actOtherBody = mockMvc.perform(get("/api/workspaces/{id}/activity", wsA)
                        .param("author", "dev-two")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        String actUnknownBody = mockMvc.perform(get("/api/workspaces/{id}/activity", wsA)
                        .param("author", "unknown-contrib-xyz")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(actOtherBody).get("error"))
                .isEqualTo(objectMapper.readTree(actUnknownBody).get("error"));
        assertThat(objectMapper.readTree(actOtherBody).get("message"))
                .isEqualTo(objectMapper.readTree(actUnknownBody).get("message"));

        // DEVELOPER can filter /activity by own login or numeric id
        mockMvc.perform(get("/api/workspaces/{id}/activity", wsA)
                        .param("author", "dev-one")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.greaterThan(0)));
        mockMvc.perform(get("/api/workspaces/{id}/activity", wsA)
                        .param("author", "1002")
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(org.hamcrest.Matchers.greaterThan(0)));

        // PM filtering /pull-requests by author login or githubId returns only that author's PRs
        for (String authorParam : List.of("dev-one", "1002")) {
            MvcResult pmAuthorRes = mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                            .param("author", authorParam)
                            .with(oauth2Login().oauth2User(pm)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(2))
                    .andReturn();
            for (JsonNode item : objectMapper.readTree(pmAuthorRes.getResponse().getContentAsString()).get("items")) {
                assertThat(item.get("author").get("githubId").asLong()).isEqualTo(1002L);
            }
        }

        // DEVELOPER opening own PR detail succeeds with reviews/commits/checkRuns; opening Dev2's PR or untracked PR returns 404
        MvcResult devDetail = mockMvc.perform(get("/api/workspaces/{id}/pull-requests/{prId}", wsA, prDev1)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ciStatus").value("FAILING"))
                .andExpect(jsonPath("$.commits[0].shortSha").value("sha-dev"))
                .andReturn();
        assertThat(devDetail.getResponse().getContentAsString()).doesNotContain("@");

        mockMvc.perform(get("/api/workspaces/{id}/pull-requests/{prId}", wsA, prDev2)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests/{prId}", wsA, prUntracked)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isNotFound());

        // 3. Repo scope: unknown, untracked, and WS B's repo all return identical 404 error + message
        String bodyUnknown = mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .param("repo", UUID.randomUUID().toString())
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String bodyUntracked = mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .param("repo", repoAUntracked.toString())
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String bodyOtherWs = mockMvc.perform(get("/api/workspaces/{id}/pull-requests", wsA)
                        .param("repo", repoB.toString())
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();

        JsonNode n1 = objectMapper.readTree(bodyUnknown);
        JsonNode n2 = objectMapper.readTree(bodyUntracked);
        JsonNode n3 = objectMapper.readTree(bodyOtherWs);
        assertThat(n1.get("error")).isEqualTo(n2.get("error")).isEqualTo(n3.get("error"));
        assertThat(n1.get("message")).isEqualTo(n2.get("message")).isEqualTo(n3.get("message"));

        // 4. /team: PM gets full metrics, memberLinked=false for 2001, bots excluded, cross-repo reviewer under repoA2 ONLY
        MvcResult pmTeam = mockMvc.perform(get("/api/workspaces/{id}/team", wsA)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andReturn();
        String pmTeamStr = pmTeam.getResponse().getContentAsString();
        assertThat(pmTeamStr).doesNotContain("dependabot[bot]").doesNotContain("codecov[bot]").doesNotContain("@");
        JsonNode teamArr = objectMapper.readTree(pmTeamStr);
        assertThat(teamArr.size()).isEqualTo(3); // 1002, 1003, 2001
        JsonNode extNode = findByGithubId(teamArr, 2001L);
        assertThat(extNode.get("memberLinked").asBoolean()).isFalse();
        assertThat(extNode.get("repos").size()).isEqualTo(1);
        assertThat(extNode.get("repos").get(0).get("fullName").asText()).isEqualTo("acme/web");
        assertThat(extNode.get("counts").get("reviewsGiven").asInt()).isEqualTo(1);
        assertThat(extNode.get("counts").get("prsOpened").asInt()).isZero();

        // DEVELOPER /team has no counts, no lastActivityAt, no memberLinked
        MvcResult devTeam = mockMvc.perform(get("/api/workspaces/{id}/team", wsA)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andReturn();
        String devTeamStr = devTeam.getResponse().getContentAsString();
        assertThat(devTeamStr).doesNotContain("counts").doesNotContain("lastActivityAt").doesNotContain("memberLinked").doesNotContain("@");

        // 5. /developers/{githubId}/profile: DEVELOPER sees own, gets 404 for Dev2; PM sees 2001, gets 404 for unknown
        mockMvc.perform(get("/api/workspaces/{id}/developers/{ghId}/profile", wsA, 1002L)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.header.memberLinked").value(true))
                .andExpect(jsonPath("$.timeline.items").isArray());
        mockMvc.perform(get("/api/workspaces/{id}/developers/{ghId}/profile", wsA, 1003L)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/workspaces/{id}/developers/{ghId}/profile", wsA, 999999L)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isNotFound());

        // 6. /repos/summary: PM sees 2 tracked repos; DEVELOPER gets 403
        mockMvc.perform(get("/api/workspaces/{id}/repos/summary", wsA)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/workspaces/{id}/repos/summary", wsA)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isForbidden());

        // 7. /activity: DEVELOPER sees only own entries
        MvcResult devAct = mockMvc.perform(get("/api/workspaces/{id}/activity", wsA)
                        .with(oauth2Login().oauth2User(dev1)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode devActItems = objectMapper.readTree(devAct.getResponse().getContentAsString()).get("items");
        assertThat(devActItems.size()).isGreaterThan(0);
        for (JsonNode item : devActItems) {
            assertThat(item.get("actor").get("githubId").asLong()).isEqualTo(1002L);
        }
    }

    @Test
    void filtersDateRangeAndDeterministicPagination() throws Exception {
        RollCallPrincipal pm = upsertUser("2001", "pm-filt", "PM Filt");
        UUID ws = createWorkspace(pm, "Filter WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 53001L, 63001L, "acme/filt", true);

        Instant now = Instant.now();
        Instant tiedTs = now.minus(1, ChronoUnit.HOURS);

        // PR opened 10 days ago, merged today -> MUST appear once in default 7-day range
        seedPr(ws, repo, 7101L, 501, "Old open merged today", "merged", false, 2001L, "pm-filt",
                "feat/old-merge", "sha-m", now.minus(10, ChronoUnit.DAYS), now.minus(10, ChronoUnit.DAYS), now.minus(2, ChronoUnit.HOURS), now.minus(2, ChronoUnit.HOURS));

        // Draft PR with wildcard characters % and _ in title
        seedPr(ws, repo, 7102L, 502, "Fix 100% latency_spike", "open", true, 2001L, "pm-filt",
                "fix/pct", "sha-d", now.minus(2, ChronoUnit.HOURS), now.minus(2, ChronoUnit.HOURS), null, null);

        // 3 PRs with identical updated_at_gh for deterministic pagination test
        for (int i = 1; i <= 3; i++) {
            seedPr(ws, repo, 7200L + i, 600 + i, "Tied PR " + i, "open", false, 2001L, "pm-filt",
                    "feat/tie-" + i, "sha-t" + i, tiedTs, tiedTs, null, null);
        }

        // state=draft matches only draft PR
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("state", "draft")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].number").value(502));

        // q with % and _ treated literally
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("q", "100% latency_spike")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].number").value(502));

        // q with #501 matches PR 501
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("q", "#501")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].number").value(501));

        // Range > 90 days rejected with 400
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("from", now.minus(91, ChronoUnit.DAYS).toString())
                        .param("to", now.toString())
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isBadRequest());

        // Tampered cursor rejected with 400
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("cursor", "not-a-valid-cursor!!!")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isBadRequest());

        // Limit > 100 capped at 100 (and page size 2 walks all 5 PRs without duplicates/gaps)
        Set<UUID> seenIds = new HashSet<>();
        String cursor = null;
        int pages = 0;
        do {
            var req = get("/api/workspaces/{id}/pull-requests", ws)
                    .param("limit", "2")
                    .with(oauth2Login().oauth2User(pm));
            if (cursor != null) {
                req = req.param("cursor", cursor);
            }
            MvcResult res = mockMvc.perform(req).andExpect(status().isOk()).andReturn();
            JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
            for (JsonNode item : root.get("items")) {
                assertThat(seenIds.add(UUID.fromString(item.get("id").asText()))).isTrue();
            }
            cursor = root.get("nextCursor").isNull() ? null : root.get("nextCursor").asText();
            pages++;
        } while (cursor != null);

        assertThat(seenIds).hasSize(5);
        assertThat(pages).isEqualTo(3);

        // Activity type filters (commit, pr_opened, pr_merged, pr_closed, review) + invalid type -> 400
        seedPr(ws, repo, 7301L, 701, "Closed without merge", "closed", false, 2001L, "pm-filt",
                "feat/closed", "sha-cl", now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS),
                null, now.minus(1, ChronoUnit.HOURS));
        UUID revPr = seedPr(ws, repo, 7302L, 702, "Reviewed PR", "open", false, 2001L, "pm-filt",
                "feat/rev", "sha-rv", now.minus(3, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), null, null);
        seedReview(ws, revPr, 9301L, 2001L, "pm-filt", "APPROVED", now.minus(30, ChronoUnit.MINUTES));
        seedCommit(ws, repo, "sha-act-1", 2001L, "pm-filt", "PM Filt", "Activity commit", now.minus(20, ChronoUnit.MINUTES), revPr);

        for (String actType : List.of("commit", "pr_opened", "pr_merged", "pr_closed", "review")) {
            MvcResult actRes = mockMvc.perform(get("/api/workspaces/{id}/activity", ws)
                            .param("type", actType)
                            .with(oauth2Login().oauth2User(pm)))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode actItems = objectMapper.readTree(actRes.getResponse().getContentAsString()).get("items");
            assertThat(actItems.size()).isGreaterThan(0);
            for (JsonNode item : actItems) {
                assertThat(item.get("type").asText()).isEqualTo(actType);
            }
        }
        mockMvc.perform(get("/api/workspaces/{id}/activity", ws)
                        .param("type", "invalid_type")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void limitCapAt100ForPullRequestsAndActivity() throws Exception {
        RollCallPrincipal pm = upsertUser("2099", "pm-cap", "PM Cap");
        UUID ws = createWorkspace(pm, "Cap 100 WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 53099L, 63099L, "acme/cap100", true);

        Instant now = Instant.now();
        seedBatchPrsAndCommits(ws, repo, 105, 105, now);

        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("from", now.minus(65, ChronoUnit.DAYS).toString())
                        .param("to", now.toString())
                        .param("limit", "200")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(100))
                .andExpect(jsonPath("$.nextCursor").isNotEmpty());

        mockMvc.perform(get("/api/workspaces/{id}/activity", ws)
                        .param("from", now.minus(65, ChronoUnit.DAYS).toString())
                        .param("to", now.toString())
                        .param("limit", "200")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(100))
                .andExpect(jsonPath("$.nextCursor").isNotEmpty());
    }

    @Test
    void queryCountDoesNotGrowWithRowCount() throws Exception {
        RollCallPrincipal pm = upsertUser("3001", "pm-nplus1", "PM N+1");
        UUID ws = createWorkspace(pm, "N+1 WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 54001L, 64001L, "acme/nplus1", true);

        Instant now = Instant.now();
        seedBatchPrsAndCommits(ws, repo, 5, 10, now);

        int prQueries5 = measureQueries(() ->
                mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws).param("limit", "100")
                        .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));
        int teamQueries5 = measureQueries(() ->
                mockMvc.perform(get("/api/workspaces/{id}/team", ws)
                        .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));

        // Seed 45 more PRs and 90 more commits (10x more rows)
        seedBatchPrsAndCommits(ws, repo, 45, 90, now);

        int prQueries50 = measureQueries(() ->
                mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws).param("limit", "100")
                        .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));
        int teamQueries50 = measureQueries(() ->
                mockMvc.perform(get("/api/workspaces/{id}/team", ws)
                        .with(oauth2Login().oauth2User(pm))).andExpect(status().isOk()));

        assertThat(prQueries50).isLessThanOrEqualTo(prQueries5);
        assertThat(teamQueries50).isLessThanOrEqualTo(teamQueries5);
    }

    @Test
    void performanceSanity5000PrsAnd20000CommitsUnder1Second() throws Exception {
        RollCallPrincipal pm = upsertUser("4001", "pm-perf", "PM Perf");
        UUID ws = createWorkspace(pm, "Perf WS");
        UUID repo = seedInstallationAndRepo(pm.getMemberId(), ws, 55001L, 65001L, "acme/perf", true);

        Instant now = Instant.now();
        seedBatchPrsAndCommits(ws, repo, 5_000, 20_000, now);

        // Seed 20 other workspaces with 300 PRs and 600 commits each so workspace_id and date filters are selective
        for (int w = 1; w <= 20; w++) {
            UUID otherWs = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO workspace (id, name, created_by, created_at) VALUES (?, ?, ?, ?)",
                    otherWs, "Other Perf WS " + w, pm.getMemberId(), Timestamp.from(now));
            UUID otherRepo = seedInstallationAndRepo(pm.getMemberId(), otherWs, 56000L + w, 66000L + w, "other/repo-" + w, true);
            seedBatchPrsAndCommits(otherWs, otherRepo, 300, 600, now);
        }

        jdbcTemplate.execute("ANALYZE pull_request");
        jdbcTemplate.execute("ANALYZE commit");
        jdbcTemplate.execute("ANALYZE pr_review");
        jdbcTemplate.execute("ANALYZE check_run");
        jdbcTemplate.execute("ANALYZE github_repo");

        // Warm-up requests
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws).param("limit", "25")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/workspaces/{id}/team", ws)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk());

        long t0 = System.nanoTime();
        mockMvc.perform(get("/api/workspaces/{id}/pull-requests", ws)
                        .param("limit", "25")
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(25));
        long prMs = (System.nanoTime() - t0) / 1_000_000L;

        long t1 = System.nanoTime();
        mockMvc.perform(get("/api/workspaces/{id}/team", ws)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk());
        long teamMs = (System.nanoTime() - t1) / 1_000_000L;

        assertThat(prMs).isLessThan(1_000L);
        assertThat(teamMs).isLessThan(1_000L);

        Timestamp fromTs = Timestamp.from(now.minus(7, ChronoUnit.DAYS));
        Timestamp toTs = Timestamp.from(now);
        List<String> prExplain = jdbcTemplate.queryForList("""
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT p.id, p.repo_id, r.full_name, p.number, p.title, p.state, p.draft
                FROM pull_request p
                JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                LEFT JOIN member_identity mi ON mi.provider = 'github' AND mi.external_id = CAST(p.author_github_id AS TEXT)
                LEFT JOIN workspace_member wm ON wm.workspace_id = p.workspace_id AND wm.member_id = mi.member_id
                WHERE p.workspace_id = ? AND r.tracked = true
                  AND (
                      (p.created_at_gh BETWEEN ? AND ?)
                      OR (p.updated_at_gh BETWEEN ? AND ?)
                      OR (p.merged_at BETWEEN ? AND ?)
                      OR (p.closed_at BETWEEN ? AND ?)
                      OR EXISTS (SELECT 1 FROM pr_review rv WHERE rv.workspace_id = p.workspace_id AND rv.pull_request_id = p.id AND rv.submitted_at BETWEEN ? AND ?)
                  )
                ORDER BY p.updated_at_gh DESC, p.id DESC LIMIT 26
                """, String.class, ws, fromTs, toTs, fromTs, toTs, fromTs, toTs, fromTs, toTs, fromTs, toTs);
        System.out.println("=== EXPLAIN_PR_LIST ===");
        prExplain.forEach(System.out::println);
        assertNoLargeSeqScan("PR_LIST", prExplain);

        List<String> teamExplain = jdbcTemplate.queryForList("""
                EXPLAIN (ANALYZE, BUFFERS)
                WITH pr_agg AS (
                    SELECT p.author_github_id AS github_id, MAX(p.author_login) AS login, COUNT(*) AS cnt
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true AND p.author_github_id IS NOT NULL
                      AND p.updated_at_gh BETWEEN ? AND ?
                    GROUP BY p.author_github_id
                ),
                commit_agg AS (
                    SELECT c.author_github_id AS github_id, MAX(c.author_login) AS login, COUNT(*) AS cnt
                    FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true AND c.author_github_id IS NOT NULL
                      AND c.committed_at BETWEEN ? AND ?
                    GROUP BY c.author_github_id
                )
                SELECT a.github_id FROM (SELECT github_id FROM pr_agg UNION SELECT github_id FROM commit_agg) a LIMIT 200
                """, String.class, ws, fromTs, toTs, ws, fromTs, toTs);
        System.out.println("=== EXPLAIN_TEAM ===");
        teamExplain.forEach(System.out::println);
        assertNoLargeSeqScan("TEAM", teamExplain);

        List<String> activityExplain = jdbcTemplate.queryForList("""
                EXPLAIN (ANALYZE, BUFFERS)
                SELECT * FROM (
                    SELECT 'commit' AS type, c.committed_at AS occurred_at, c.id AS item_id
                    FROM commit c JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true AND c.committed_at BETWEEN ? AND ?
                    UNION ALL
                    SELECT 'pr_opened' AS type, p.created_at_gh AS occurred_at, p.id AS item_id
                    FROM pull_request p JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true AND p.created_at_gh BETWEEN ? AND ?
                ) feed ORDER BY feed.occurred_at DESC, feed.item_id DESC LIMIT 26
                """, String.class, ws, fromTs, toTs, ws, fromTs, toTs);
        System.out.println("=== EXPLAIN_ACTIVITY ===");
        activityExplain.forEach(System.out::println);
        assertNoLargeSeqScan("ACTIVITY", activityExplain);
    }

    private static void assertNoLargeSeqScan(String label, List<String> planLines) {
        String plan = String.join("\n", planLines);
        assertThat(plan)
                .as("Query plan %s must not Seq Scan pull_request or commit", label)
                .doesNotContain("Seq Scan on pull_request")
                .doesNotContain("Seq Scan on commit");
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private int measureQueries(ThrowingRunnable action) throws Exception {
        QueryCountingConfig.QUERY_COUNT.set(0);
        QueryCountingConfig.COUNTING.set(true);
        try {
            action.run();
            return QueryCountingConfig.QUERY_COUNT.get();
        } finally {
            QueryCountingConfig.COUNTING.set(false);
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
            prBatch.add(new Object[]{
                    UUID.randomUUID(), ws, repo, 900_000L + n, n, "Perf PR " + n,
                    (n % 3 == 0 ? "merged" : "open"), false, authorId, "dev-" + (n % 30),
                    "main", "feat/" + n, "sha-perf-" + n, 10, 2, 1,
                    ts, ts, null, (n % 3 == 0 ? ts : null), null, ts, ts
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
                    UUID.randomUUID(), ws, repo, "perf-commit-sha-" + n, authorId, "dev-" + (n % 30),
                    "Dev " + (n % 30), "Commit subject " + n, ts, null, "main"
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO commit (
                    id, workspace_id, repo_id, sha, author_github_id, author_login, author_name,
                    message_subject, committed_at, pull_request_id, branch
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, commitBatch);
    }

    private static JsonNode findByGithubId(JsonNode arr, long githubId) {
        for (JsonNode n : arr) {
            if (n.get("githubId").asLong() == githubId) {
                return n;
            }
        }
        throw new AssertionError("Missing githubId " + githubId);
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
        return seedRepoWithInst(wsId, instRowId, ghRepoId, fullName, tracked);
    }

    private UUID seedRepo(UUID wsId, long installationId, long ghRepoId, String fullName, boolean tracked) {
        UUID instRowId = jdbcTemplate.queryForObject(
                "SELECT id FROM github_installation WHERE workspace_id = ? AND installation_id = ?",
                UUID.class, wsId, installationId);
        return seedRepoWithInst(wsId, instRowId, ghRepoId, fullName, tracked);
    }

    private UUID seedRepoWithInst(UUID wsId, UUID instRowId, long ghRepoId, String fullName, boolean tracked) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO github_repo (id, workspace_id, installation_id, github_repo_id, full_name, private, default_branch, tracked)
                VALUES (?, ?, ?, ?, ?, true, 'main', ?)
                """, id, wsId, instRowId, ghRepoId, fullName, tracked);
        return id;
    }

    private UUID seedPr(UUID wsId, UUID repoId, long ghPrId, int number, String title, String state, boolean draft,
                        long authorId, String authorLogin, String headRef, String headSha,
                        Instant createdAt, Instant updatedAt, Instant mergedAt, Instant closedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO pull_request (
                    id, workspace_id, repo_id, github_pr_id, number, title, state, draft,
                    author_github_id, author_login, base_ref, head_ref, head_sha,
                    additions, deletions, changed_files,
                    created_at_gh, updated_at_gh, merged_at, closed_at, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'main', ?, ?, 10, 2, 1, ?, ?, ?, ?, ?, ?)
                """, id, wsId, repoId, ghPrId, number, title, state, draft,
                authorId, authorLogin, headRef, headSha,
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
