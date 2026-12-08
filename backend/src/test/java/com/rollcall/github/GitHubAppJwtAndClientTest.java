package com.rollcall.github;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class GitHubAppJwtAndClientTest {

    private WireMockServer wireMock;
    private KeyPair keyPair;
    private String base64Pkcs8Pem;

    @BeforeEach
    void setUp() throws Exception {
        wireMock = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMock.start();

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        keyPair = kpg.generateKeyPair();

        String pkcs8Pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        base64Pkcs8Pem = Base64.getEncoder().encodeToString(pkcs8Pem.getBytes(StandardCharsets.UTF_8));
    }

    @AfterEach
    void tearDown() {
        wireMock.stop();
    }

    @Test
    void appJwtHasRs256IssIatExpAndVerifiesWithPublicKey() throws Exception {
        Instant fixedNow = Instant.parse("2026-12-02T12:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);

        GitHubAppJwtProvider provider = new GitHubAppJwtProvider(
                "98765",
                (RSAPrivateKey) keyPair.getPrivate(),
                fixedClock
        );

        String jwtString = provider.createAppJwt();
        SignedJWT parsed = SignedJWT.parse(jwtString);

        assertThat(parsed.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.RS256);
        assertThat(parsed.verify(new RSASSAVerifier((RSAPublicKey) keyPair.getPublic()))).isTrue();
        assertThat(parsed.getJWTClaimsSet().getIssuer()).isEqualTo("98765");
        assertThat(parsed.getJWTClaimsSet().getIssueTime().toInstant()).isEqualTo(fixedNow.minusSeconds(60));
        assertThat(parsed.getJWTClaimsSet().getExpirationTime().toInstant())
                .isEqualTo(fixedNow.plusSeconds(9 * 60L))
                .isBeforeOrEqualTo(fixedNow.plusSeconds(10 * 60L));
    }

    @Test
    void supportsBothPkcs8AndPkcs1PemPrivateKeys() throws Exception {
        RSAPrivateKey parsedPkcs8 = GitHubAppJwtProvider.parsePemPrivateKey(base64Pkcs8Pem);
        assertThat(parsedPkcs8.getModulus()).isEqualTo(((RSAPrivateKey) keyPair.getPrivate()).getModulus());

        // Extract PKCS#1 octet string from PKCS#8 DER (last ASN.1 OCTET STRING) and wrap as PKCS#1 PEM
        byte[] pkcs8Der = keyPair.getPrivate().getEncoded();
        byte[] pkcs1Der = extractPkcs1FromPkcs8(pkcs8Der);
        String pkcs1Pem = "-----BEGIN RSA PRIVATE KEY-----\n"
                + Base64.getEncoder().encodeToString(pkcs1Der)
                + "\n-----END RSA PRIVATE KEY-----\n";
        String base64Pkcs1 = Base64.getEncoder().encodeToString(pkcs1Pem.getBytes(StandardCharsets.UTF_8));

        RSAPrivateKey parsedPkcs1 = GitHubAppJwtProvider.parsePemPrivateKey(base64Pkcs1);
        assertThat(parsedPkcs1.getModulus()).isEqualTo(((RSAPrivateKey) keyPair.getPrivate()).getModulus());
    }

    @Test
    void installationTokenIsCachedRefreshedNearExpiryAndRetriedOnceOn401() {
        AtomicReference<Instant> clockRef = new AtomicReference<>(Instant.parse("2026-12-02T12:00:00Z"));
        Clock mutableClock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return clockRef.get(); }
        };

        GitHubProperties props = new GitHubProperties(
                wireMock.baseUrl(),
                wireMock.baseUrl(),
                new GitHubProperties.App("98765", "rollcall-test", "cid", "csec", base64Pkcs8Pem, "whsec")
        );
        GitHubAppJwtProvider jwtProvider = new GitHubAppJwtProvider("98765", (RSAPrivateKey) keyPair.getPrivate(), mutableClock);
        RestClientGitHubClient client = new RestClientGitHubClient(RestClient.builder(), props, jwtProvider, mutableClock);

        // First token expires in 10 minutes
        wireMock.stubFor(post(urlEqualTo("/app/installations/777/access_tokens"))
                .inScenario("token-refresh")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"inst-token-1\",\"expires_at\":\"2026-12-02T12:10:00Z\"}"))
                .willSetStateTo("second"));

        wireMock.stubFor(post(urlEqualTo("/app/installations/777/access_tokens"))
                .inScenario("token-refresh")
                .whenScenarioStateIs("second")
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"inst-token-2\",\"expires_at\":\"2026-12-02T13:00:00Z\"}"))
                .willSetStateTo("third"));

        wireMock.stubFor(post(urlEqualTo("/app/installations/777/access_tokens"))
                .inScenario("token-refresh")
                .whenScenarioStateIs("third")
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"inst-token-3\",\"expires_at\":\"2026-12-02T14:00:00Z\"}")));

        wireMock.stubFor(get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer inst-token-1"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withHeader("X-RateLimit-Remaining", "4999")
                        .withHeader("X-RateLimit-Reset", "1796216400")
                        .withBody("{\"repositories\":[{\"id\":1,\"full_name\":\"acme/api\",\"private\":true,\"default_branch\":\"main\"}]}")));

        // 1. Two calls within cache window reuse inst-token-1
        assertThat(client.listInstallationRepositories(777L)).hasSize(1);
        clockRef.set(Instant.parse("2026-12-02T12:04:00Z"));
        assertThat(client.listInstallationRepositories(777L)).hasSize(1);
        wireMock.verify(1, postRequestedFor(urlEqualTo("/app/installations/777/access_tokens")));

        // 2. Advance to 12:06 (< 5 min remaining on 12:10 expiry) -> refreshes to inst-token-2
        clockRef.set(Instant.parse("2026-12-02T12:06:00Z"));
        wireMock.stubFor(get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer inst-token-2"))
                .willReturn(aResponse().withStatus(401).withBody("{\"message\":\"Bad credentials\"}")));
        wireMock.stubFor(get(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer inst-token-3"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"repositories\":[{\"id\":1,\"full_name\":\"acme/api\",\"private\":true,\"default_branch\":\"main\"}]}")));

        // inst-token-2 returns 401 -> evicts cache, fetches inst-token-3, retries once -> succeeds
        assertThat(client.listInstallationRepositories(777L)).hasSize(1);
        wireMock.verify(3, postRequestedFor(urlEqualTo("/app/installations/777/access_tokens")));
        wireMock.verify(1, getRequestedFor(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer inst-token-2")));
        wireMock.verify(1, getRequestedFor(urlEqualTo("/installation/repositories?per_page=100&page=1"))
                .withHeader("Authorization", equalTo("Bearer inst-token-3")));
    }

    @Test
    void paginationFollowsPagesAndEnforces20PageHardCap() {
        GitHubProperties props = new GitHubProperties(
                wireMock.baseUrl(),
                wireMock.baseUrl(),
                new GitHubProperties.App("98765", "rollcall-test", "cid", "csec", base64Pkcs8Pem, "whsec")
        );
        GitHubAppJwtProvider jwtProvider = new GitHubAppJwtProvider(props);
        RestClientGitHubClient client = new RestClientGitHubClient(RestClient.builder(), props, jwtProvider);

        wireMock.stubFor(post(urlEqualTo("/app/installations/888/access_tokens"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"token\":\"pag-token\",\"expires_at\":\"2099-01-01T00:00:00Z\"}")));

        // Return 100 items per page for pages 1..21 so we can verify the 20-page cap stops at 2000 items
        for (int page = 1; page <= 21; page++) {
            StringBuilder reposJson = new StringBuilder("{\"repositories\":[");
            for (int i = 0; i < 100; i++) {
                long id = (page - 1L) * 100L + i + 1L;
                if (i > 0) reposJson.append(",");
                reposJson.append("{\"id\":").append(id)
                        .append(",\"full_name\":\"acme/repo-").append(id)
                        .append("\",\"private\":false,\"default_branch\":\"main\"}");
            }
            reposJson.append("]}");

            wireMock.stubFor(get(urlEqualTo("/installation/repositories?per_page=100&page=" + page))
                    .willReturn(aResponse()
                            .withStatus(200)
                            .withHeader("Content-Type", "application/json")
                            .withBody(reposJson.toString())));
        }

        List<GitHubClient.GitHubRepoInfo> repos = client.listInstallationRepositories(888L);
        assertThat(repos).hasSize(2000);
        wireMock.verify(0, getRequestedFor(urlEqualTo("/installation/repositories?per_page=100&page=21")));
    }

    @Test
    void getInstallationMaps404ToTypedExceptionWithoutLeakingBody() {
        GitHubProperties props = new GitHubProperties(
                wireMock.baseUrl(),
                wireMock.baseUrl(),
                new GitHubProperties.App("98765", "rollcall-test", "cid", "csec", base64Pkcs8Pem, "whsec")
        );
        GitHubAppJwtProvider jwtProvider = new GitHubAppJwtProvider(props);
        RestClientGitHubClient client = new RestClientGitHubClient(RestClient.builder(), props, jwtProvider);

        wireMock.stubFor(get(urlEqualTo("/app/installations/999"))
                .willReturn(aResponse()
                        .withStatus(404)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"message\":\"SECRET_INTERNAL_GITHUB_BODY\"}")));

        assertThatThrownBy(() -> client.getInstallation(999L))
                .isInstanceOf(GitHubInstallationUnavailableException.class)
                .hasMessageNotContaining("SECRET_INTERNAL_GITHUB_BODY");
    }

    private static byte[] extractPkcs1FromPkcs8(byte[] pkcs8Der) {
        // PKCS#8 PrivateKeyInfo: SEQUENCE { version INTEGER(0), algId SEQUENCE, privateKey OCTET STRING }
        int idx = 0;
        if (pkcs8Der[idx++] != 0x30) throw new IllegalStateException("Expected SEQUENCE");
        idx += lengthFieldSize(pkcs8Der, idx);
        // version
        if (pkcs8Der[idx++] != 0x02) throw new IllegalStateException("Expected INTEGER");
        int verLen = pkcs8Der[idx++];
        idx += verLen;
        // algId
        if (pkcs8Der[idx++] != 0x30) throw new IllegalStateException("Expected algId SEQUENCE");
        int algLen = pkcs8Der[idx++];
        idx += algLen;
        // privateKey OCTET STRING
        if (pkcs8Der[idx++] != 0x04) throw new IllegalStateException("Expected OCTET STRING");
        int lenBytes = lengthFieldSize(pkcs8Der, idx);
        int octLen = readDerLength(pkcs8Der, idx);
        idx += lenBytes;
        ByteArrayOutputStream out = new ByteArrayOutputStream(octLen);
        out.write(pkcs8Der, idx, octLen);
        return out.toByteArray();
    }

    private static int lengthFieldSize(byte[] der, int idx) {
        int b = der[idx] & 0xFF;
        return (b < 128) ? 1 : 1 + (b & 0x7F);
    }

    private static int readDerLength(byte[] der, int idx) {
        int b = der[idx] & 0xFF;
        if (b < 128) return b;
        int n = b & 0x7F;
        int len = 0;
        for (int i = 0; i < n; i++) {
            len = (len << 8) | (der[idx + 1 + i] & 0xFF);
        }
        return len;
    }
}
