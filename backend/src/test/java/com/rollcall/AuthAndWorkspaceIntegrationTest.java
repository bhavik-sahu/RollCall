package com.rollcall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rollcall.auth.MemberIdentityUpsertService;
import com.rollcall.auth.RollCallPrincipal;
import com.rollcall.member.MemberIdentity;
import com.rollcall.member.MemberIdentityRepository;
import com.rollcall.member.MemberRepository;
import com.rollcall.workspace.WorkspaceMemberRepository;
import com.rollcall.workspace.WorkspaceRole;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
class AuthAndWorkspaceIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_m1_test")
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
        registry.add("GITHUB_APP_ID", () -> "12345");
        registry.add("GITHUB_APP_SLUG", () -> "rollcall-test");
        registry.add("GITHUB_APP_CLIENT_ID", () -> "test-app-client-id");
        registry.add("GITHUB_APP_CLIENT_SECRET", () -> "test-app-client-secret");
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", AuthAndWorkspaceIntegrationTest::generateFakeBase64Pem);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> "test-webhook-secret");
    }

    private static String generateFakeBase64Pem() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(2048);
            KeyPair kp = kpg.generateKeyPair();
            String b64Der = Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded());
            String pem = "-----BEGIN PRIVATE KEY-----\n" + b64Der + "\n-----END PRIVATE KEY-----\n";
            return Base64.getEncoder().encodeToString(pem.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemberIdentityUpsertService upsertService;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private MemberIdentityRepository memberIdentityRepository;

    @Autowired
    private WorkspaceMemberRepository workspaceMemberRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private RollCallPrincipal createOrUpdateGithubUser(String externalId, String login, String name) {
        return upsertService.upsertGithubUser(
                externalId,
                login,
                name,
                "https://avatars.example/" + login,
                login + "@acme.dev",
                Map.of("id", externalId, "login", login)
        );
    }

    @Test
    void unauthenticatedApiMeReturns401Json() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void loginUpsertCreatesReusesAndUpdatesLogin() {
        long initialMembers = memberRepository.count();

        RollCallPrincipal first = createOrUpdateGithubUser("90001", "octo-old", "Octo One");
        assertThat(memberRepository.count()).isEqualTo(initialMembers + 1);

        RollCallPrincipal second = createOrUpdateGithubUser("90001", "octo-old", "Octo One");
        assertThat(second.getMemberId()).isEqualTo(first.getMemberId());
        assertThat(memberRepository.count()).isEqualTo(initialMembers + 1);

        RollCallPrincipal renamed = createOrUpdateGithubUser("90001", "octo-new", "Octo Renamed");
        assertThat(renamed.getMemberId()).isEqualTo(first.getMemberId());
        assertThat(renamed.getGithubLogin()).isEqualTo("octo-new");

        MemberIdentity stored = memberIdentityRepository
                .findByProviderAndExternalId("github", "90001")
                .orElseThrow();
        assertThat(stored.getLogin()).isEqualTo("octo-new");
    }

    @Test
    void workspaceCreationMakesCreatorPmAndShowsInMe() throws Exception {
        RollCallPrincipal pm = createOrUpdateGithubUser("90002", "pm-creator", "PM Creator");

        MvcResult createRes = mockMvc.perform(post("/api/workspaces")
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Core Platform"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Core Platform"))
                .andExpect(jsonPath("$.role").value("PM"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String workspaceId = created.get("id").asText();

        mockMvc.perform(get("/api/me").with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.githubLogin").value("pm-creator"))
                .andExpect(jsonPath("$.workspaces[0].workspaceId").value(workspaceId))
                .andExpect(jsonPath("$.workspaces[0].role").value("PM"));
    }

    @Test
    void developerGets403OnPmOnlyEndpoints() throws Exception {
        RollCallPrincipal pm = createOrUpdateGithubUser("90003", "pm-owner", "PM Owner");
        RollCallPrincipal dev = createOrUpdateGithubUser("90004", "dev-user", "Dev User");

        UUID workspaceId = createWorkspaceAs(pm, "Dev Role Check");
        inviteAndAccept(pm, workspaceId, "DEVELOPER", null, dev);

        mockMvc.perform(get("/api/workspaces/{id}/members", workspaceId)
                        .with(oauth2Login().oauth2User(dev)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"));

        mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(dev))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": "DEVELOPER"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/workspaces/{id}/members/{memberId}", workspaceId, pm.getMemberId())
                        .with(oauth2Login().oauth2User(dev))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": "DEVELOPER"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/workspaces/{id}/members/{memberId}", workspaceId, pm.getMemberId())
                        .with(oauth2Login().oauth2User(dev))
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    static Stream<Arguments> workspaceScopedEndpoints() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "", null),
                Arguments.of(HttpMethod.GET, "/members", null),
                Arguments.of(HttpMethod.GET, "/invites", null),
                Arguments.of(HttpMethod.POST, "/invites", "{\"role\":\"DEVELOPER\"}"),
                Arguments.of(HttpMethod.DELETE, "/invites/" + UUID.randomUUID(), null),
                Arguments.of(HttpMethod.PATCH, "/members/{targetMemberId}", "{\"role\":\"DEVELOPER\"}"),
                Arguments.of(HttpMethod.DELETE, "/members/{targetMemberId}", null),
                Arguments.of(HttpMethod.POST, "/github/install-url", null),
                Arguments.of(HttpMethod.GET, "/github/installation", null),
                Arguments.of(HttpMethod.DELETE, "/github/installation", null),
                Arguments.of(HttpMethod.GET, "/github/repos/available", null),
                Arguments.of(HttpMethod.PUT, "/github/repos/tracked", "{\"githubRepoIds\":[]}"),
                Arguments.of(HttpMethod.GET, "/repos", null),
                Arguments.of(HttpMethod.POST, "/github/backfill", null),
                Arguments.of(HttpMethod.GET, "/github/backfill", null),
                Arguments.of(HttpMethod.GET, "/ingest/status", null),
                Arguments.of(HttpMethod.GET, "/pull-requests", null),
                Arguments.of(HttpMethod.GET, "/pull-requests/" + UUID.randomUUID(), null),
                Arguments.of(HttpMethod.GET, "/team", null),
                Arguments.of(HttpMethod.GET, "/developers/12345/profile", null),
                Arguments.of(HttpMethod.GET, "/activity", null),
                Arguments.of(HttpMethod.GET, "/repos/summary", null),
                Arguments.of(HttpMethod.GET, "/flags", null),
                Arguments.of(HttpMethod.POST, "/flags/dismiss", "{\"rule\":\"STALE_REVIEW\",\"subjectKey\":\"pr:00000000-0000-0000-0000-000000000000\"}"),
                Arguments.of(HttpMethod.DELETE, "/flags/dismiss", "{\"rule\":\"STALE_REVIEW\",\"subjectKey\":\"pr:00000000-0000-0000-0000-000000000000\"}"),
                Arguments.of(HttpMethod.GET, "/settings", null),
                Arguments.of(HttpMethod.PATCH, "/settings", "{\"staleReviewDays\":3}"),
                Arguments.of(HttpMethod.GET, "/summary", null),
                Arguments.of(HttpMethod.GET, "/standup", null)
        );
    }

    @ParameterizedTest
    @MethodSource("workspaceScopedEndpoints")
    void nonMemberGets404OnAllWorkspaceScopedEndpoints(HttpMethod method, String subPath, String body) throws Exception {
        RollCallPrincipal userA = createOrUpdateGithubUser("90005", "tenant-a-user", "User A");
        RollCallPrincipal userB = createOrUpdateGithubUser("90006", "tenant-b-user", "User B");

        createWorkspaceAs(userA, "Workspace A");
        UUID workspaceB = createWorkspaceAs(userB, "Workspace B");

        String path = ("/api/workspaces/" + workspaceB + subPath)
                .replace("{targetMemberId}", userB.getMemberId().toString());

        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.request(method, path)
                .with(oauth2Login().oauth2User(userA));

        if (method != HttpMethod.GET) {
            req = req.with(csrf());
        }
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        }

        mockMvc.perform(req)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void inviteLifecycleSecurityAndHashingRules() throws Exception {
        RollCallPrincipal pm = createOrUpdateGithubUser("90007", "invite-pm", "Invite PM");
        RollCallPrincipal dev = createOrUpdateGithubUser("90008", "invite-dev", "Invite Dev");
        RollCallPrincipal other = createOrUpdateGithubUser("90009", "other-user", "Other User");

        UUID workspaceId = createWorkspaceAs(pm, "Invite Flow Workspace");

        // 1. Create invite restricted to "Invite-Dev" (case-insensitive check)
        MvcResult createInviteRes = mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": "DEVELOPER", "githubLogin": "Invite-Dev"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.acceptUrl").isNotEmpty())
                .andReturn();

        JsonNode inviteJson = objectMapper.readTree(createInviteRes.getResponse().getContentAsString());
        String inviteId = inviteJson.get("id").asText();
        String rawToken = inviteJson.get("token").asText();

        // Raw token must NOT appear in DB (only SHA-256 hash)
        String storedHash = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM invite WHERE id = ?::uuid",
                String.class,
                inviteId
        );
        assertThat(storedHash).isNotBlank().isNotEqualTo(rawToken).hasSize(64);

        // Raw token & tokenHash must NOT appear in pending invites list response
        MvcResult listRes = mockMvc.perform(get("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andReturn();
        String listBody = listRes.getResponse().getContentAsString();
        assertThat(listBody).doesNotContain(rawToken).doesNotContain(storedHash);

        // 2. githubLogin mismatch -> same generic 404 as any invalid token
        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(other))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Invalid or expired invite"));

        // 3. Valid accept -> 200
        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(dev))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaceId").value(workspaceId.toString()))
                .andExpect(jsonPath("$.role").value("DEVELOPER"));

        // 4. Second use of same token -> generic 404
        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(dev))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // 5. Unknown token -> same generic 404
        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(other))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"completely-unknown-token\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // 6. Revoked token -> generic 404
        String revokedToken = createInviteToken(pm, workspaceId, "DEVELOPER", null);
        String revokedId = jdbcTemplate.queryForObject(
                "SELECT id::text FROM invite WHERE workspace_id = ?::uuid AND accepted_at IS NULL AND revoked_at IS NULL ORDER BY created_at DESC LIMIT 1",
                String.class,
                workspaceId.toString()
        );
        mockMvc.perform(delete("/api/workspaces/{id}/invites/{inviteId}", workspaceId, revokedId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(other))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + revokedToken + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // 7. Expired token -> generic 404
        String expiredToken = createInviteToken(pm, workspaceId, "DEVELOPER", null);
        jdbcTemplate.update(
                "UPDATE invite SET expires_at = ? WHERE workspace_id = ?::uuid AND accepted_at IS NULL AND revoked_at IS NULL",
                java.sql.Timestamp.from(Instant.now().minus(1, ChronoUnit.HOURS)),
                workspaceId.toString()
        );

        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(other))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + expiredToken + "\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void lastPmCannotBeDemotedOrRemovedUntilSecondPmExists() throws Exception {
        RollCallPrincipal pm1 = createOrUpdateGithubUser("90010", "pm-one", "PM One");
        RollCallPrincipal pm2 = createOrUpdateGithubUser("90011", "pm-two", "PM Two");

        UUID workspaceId = createWorkspaceAs(pm1, "Last PM Guard");

        // Cannot demote the only PM -> 409
        mockMvc.perform(patch("/api/workspaces/{id}/members/{memberId}", workspaceId, pm1.getMemberId())
                        .with(oauth2Login().oauth2User(pm1))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": "DEVELOPER"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));

        // Cannot remove the only PM -> 409
        mockMvc.perform(delete("/api/workspaces/{id}/members/{memberId}", workspaceId, pm1.getMemberId())
                        .with(oauth2Login().oauth2User(pm1))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));

        // Add a second PM; now pm1 can be demoted to DEVELOPER -> 200
        inviteAndAccept(pm1, workspaceId, "PM", null, pm2);

        mockMvc.perform(patch("/api/workspaces/{id}/members/{memberId}", workspaceId, pm1.getMemberId())
                        .with(oauth2Login().oauth2User(pm2))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": "DEVELOPER"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("DEVELOPER"));
    }

    @Test
    void acceptUrlUsesConfiguredBaseUrlEvenWithDifferentHostHeaders() throws Exception {
        RollCallPrincipal pm = createOrUpdateGithubUser("90012", "host-test-pm", "Host Test PM");
        UUID workspaceId = createWorkspaceAs(pm, "Base URL Workspace");

        mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .header("Host", "evil.attacker.test")
                        .header("X-Forwarded-Host", "evil.forwarded.test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"role": "DEVELOPER"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.acceptUrl").value(org.hamcrest.Matchers.startsWith("https://rollcall.example.com/#/invite/")));
    }

    @Test
    void oauthAuthorizationRedirectUriUsesConfiguredAppBaseUrlRegardlessOfHostHeaders() throws Exception {
        mockMvc.perform(get("/oauth2/authorization/github")
                        .header("Host", "evil.attacker.test")
                        .header("X-Forwarded-Host", "evil.forwarded.test")
                        .header("X-Forwarded-Proto", "http"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString(
                        "redirect_uri=https://rollcall.example.com/login/oauth2/code/github"
                )));
    }

    @Test
    void oauthLoginFailureRedirectsToAppBaseUrlWithFixedErrorCode() throws Exception {
        mockMvc.perform(get("/login/oauth2/code/github")
                        .queryParam("error", "access_denied"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://rollcall.example.com/#/login?error=login_failed"));
    }

    @Test
    void nonMemberCannotReadMembersOrInvitesViaGuessedUuidAnd404BodyIsIdentical() throws Exception {
        RollCallPrincipal userA = createOrUpdateGithubUser("90013", "guess-user-a", "Guess User A");
        RollCallPrincipal userB = createOrUpdateGithubUser("90014", "guess-user-b", "Guess User B");

        createWorkspaceAs(userA, "Guess Workspace A");
        UUID existingWorkspaceB = createWorkspaceAs(userB, "Guess Workspace B");
        UUID nonExistentWorkspace = UUID.randomUUID();

        for (String subPath : new String[]{"/members", "/invites"}) {
            MvcResult existingRes = mockMvc.perform(get("/api/workspaces/{id}" + subPath, existingWorkspaceB)
                            .with(oauth2Login().oauth2User(userA)))
                    .andExpect(status().isNotFound())
                    .andReturn();

            MvcResult nonExistentRes = mockMvc.perform(get("/api/workspaces/{id}" + subPath, nonExistentWorkspace)
                            .with(oauth2Login().oauth2User(userA)))
                    .andExpect(status().isNotFound())
                    .andReturn();

            JsonNode existingJson = objectMapper.readTree(existingRes.getResponse().getContentAsString());
            JsonNode nonExistentJson = objectMapper.readTree(nonExistentRes.getResponse().getContentAsString());

            assertThat(existingJson.get("error")).isEqualTo(nonExistentJson.get("error"));
            assertThat(existingJson.get("message")).isEqualTo(nonExistentJson.get("message"));
            assertThat(existingJson.get("error").asText()).isEqualTo("NOT_FOUND");
        }
    }

    @Test
    void nullPrimaryEmailIsHandledSafelyAcrossLoginAndMeEndpoint() throws Exception {
        RollCallPrincipal noEmailUser = upsertService.upsertGithubUser(
                "90015",
                "no-email-user",
                "No Email User",
                null,
                null,
                Map.of("id", "90015", "login", "no-email-user")
        );

        mockMvc.perform(get("/api/me").with(oauth2Login().oauth2User(noEmailUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.githubLogin").value("no-email-user"))
                .andExpect(jsonPath("$.primaryEmail").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void concurrentInviteAcceptAllowsOnlyOneWinner() throws Exception {
        RollCallPrincipal pm = createOrUpdateGithubUser("90016", "conc-inv-pm", "Conc Inv PM");
        RollCallPrincipal user1 = createOrUpdateGithubUser("90017", "conc-inv-u1", "Conc Inv U1");
        RollCallPrincipal user2 = createOrUpdateGithubUser("90018", "conc-inv-u2", "Conc Inv U2");

        UUID workspaceId = createWorkspaceAs(pm, "Concurrent Invite Workspace");
        String token = createInviteToken(pm, workspaceId, "DEVELOPER", null);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> task1 = () -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/invites/accept")
                                .with(oauth2Login().oauth2User(user1))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"token\":\"" + token + "\"}"))
                        .andReturn().getResponse().getStatus();
            };
            Callable<Integer> task2 = () -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(post("/api/invites/accept")
                                .with(oauth2Login().oauth2User(user2))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"token\":\"" + token + "\"}"))
                        .andReturn().getResponse().getStatus();
            };

            Future<Integer> f1 = pool.submit(task1);
            Future<Integer> f2 = pool.submit(task2);
            ready.await();
            start.countDown();

            List<Integer> statuses = List.of(f1.get(), f2.get());
            assertThat(statuses).containsExactlyInAnyOrder(200, 404);
        }
    }

    @Test
    void concurrentLastPmDemotionLeavesAtLeastOnePm() throws Exception {
        RollCallPrincipal pm1 = createOrUpdateGithubUser("90019", "conc-pm-1", "Conc PM 1");
        RollCallPrincipal pm2 = createOrUpdateGithubUser("90020", "conc-pm-2", "Conc PM 2");

        UUID workspaceId = createWorkspaceAs(pm1, "Concurrent Last PM Workspace");
        inviteAndAccept(pm1, workspaceId, "PM", null, pm2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> demotePm2AsPm1 = () -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(patch("/api/workspaces/{id}/members/{memberId}", workspaceId, pm2.getMemberId())
                                .with(oauth2Login().oauth2User(pm1))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"DEVELOPER\"}"))
                        .andReturn().getResponse().getStatus();
            };
            Callable<Integer> demotePm1AsPm2 = () -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(patch("/api/workspaces/{id}/members/{memberId}", workspaceId, pm1.getMemberId())
                                .with(oauth2Login().oauth2User(pm2))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"DEVELOPER\"}"))
                        .andReturn().getResponse().getStatus();
            };

            Future<Integer> f1 = pool.submit(demotePm2AsPm1);
            Future<Integer> f2 = pool.submit(demotePm1AsPm2);
            ready.await();
            start.countDown();

            List<Integer> statuses = List.of(f1.get(), f2.get());
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            assertThat(workspaceMemberRepository.countByWorkspaceIdAndRole(workspaceId, WorkspaceRole.PM))
                    .isGreaterThanOrEqualTo(1);
        }
    }

    private UUID createWorkspaceAs(RollCallPrincipal user, String name) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/workspaces")
                        .with(oauth2Login().oauth2User(user))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText());
    }

    private String createInviteToken(
            RollCallPrincipal pm,
            UUID workspaceId,
            String role,
            String githubLogin
    ) throws Exception {
        String body = githubLogin == null
                ? "{\"role\":\"" + role + "\"}"
                : "{\"role\":\"" + role + "\",\"githubLogin\":\"" + githubLogin + "\"}";
        MvcResult res = mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private void inviteAndAccept(
            RollCallPrincipal pm,
            UUID workspaceId,
            String role,
            String githubLogin,
            RollCallPrincipal invitee
    ) throws Exception {
        String token = createInviteToken(pm, workspaceId, role, githubLogin);
        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(invitee))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void inviteLabelAndGithubLoginValidationAndListResponse() throws Exception {
        RollCallPrincipal pm = createOrUpdateGithubUser("90051", "invite-label-pm", "Invite Label PM");
        RollCallPrincipal dev = createOrUpdateGithubUser("90052", "sara-dev1", "Sara Dev");
        UUID workspaceId = createWorkspaceAs(pm, "Invite Label Workspace");

        // 1. Valid label (trimmed) + @-prefixed githubLogin normalized
        MvcResult created = mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "role": "DEVELOPER",
                                  "githubLogin": "  @Sara-Dev1  ",
                                  "label": "  Backend Contractor  "
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.githubLogin").value("Sara-Dev1"))
                .andExpect(jsonPath("$.label").value("Backend Contractor"))
                .andReturn();

        String rawToken = objectMapper.readTree(created.getResponse().getContentAsString()).get("token").asText();

        // 2. GET /invites returns label, normalized githubLogin, createdBy display name, and NEVER token or hash
        String listJson = mockMvc.perform(get("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("Backend Contractor"))
                .andExpect(jsonPath("$[0].githubLogin").value("Sara-Dev1"))
                .andExpect(jsonPath("$[0].createdBy").value("Invite Label PM"))
                .andExpect(jsonPath("$[0].token").doesNotExist())
                .andExpect(jsonPath("$[0].tokenHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(listJson).doesNotContain(rawToken);
        assertThat(listJson).doesNotContain("@");

        // 3. Label > 60 chars rejected with 400
        String tooLongLabel = "a".repeat(61);
        mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"DEVELOPER\",\"label\":\"" + tooLongLabel + "\"}"))
                .andExpect(status().isBadRequest());

        // 4. Label with control characters rejected with 400
        mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                        .with(oauth2Login().oauth2User(pm))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"DEVELOPER\",\"label\":\"Line1\\nLine2\"}"))
                .andExpect(status().isBadRequest());

        // 5. Invalid GitHub usernames rejected with 400
        for (String badLogin : List.of("-leading", "trailing-", "double--hyphen", "a".repeat(40), "has space")) {
            mockMvc.perform(post("/api/workspaces/{id}/invites", workspaceId)
                            .with(oauth2Login().oauth2User(pm))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"DEVELOPER\",\"githubLogin\":\"" + badLogin + "\"}"))
                    .andExpect(status().isBadRequest());
        }

        // 6. Case-insensitive accept succeeds for Sara-Dev1 -> sara-dev1
        mockMvc.perform(post("/api/invites/accept")
                        .with(oauth2Login().oauth2User(dev))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\"}"))
                .andExpect(status().isOk());
    }
}
