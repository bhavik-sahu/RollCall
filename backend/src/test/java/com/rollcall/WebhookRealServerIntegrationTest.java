package com.rollcall;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebhookRealServerIntegrationTest {

    private static final String WEBHOOK_SECRET = "test-webhook-secret-real-server";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_m55_real_test")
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
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", WebhookRealServerIntegrationTest::generateFakeBase64Pem);
        registry.add("GITHUB_APP_WEBHOOK_SECRET", () -> WEBHOOK_SECRET);
    }

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Test
    void realServerWebhookPathsSignaturesHeadersAndNoSetCookie() throws Exception {
        byte[] payload = "{\"action\":\"ping\",\"installation\":{\"id\":999999}}".getBytes(StandardCharsets.UTF_8);
        String validSig = sign(payload);

        for (String path : List.of("/api/github/webhook", "/api/github/webhook/")) {
            // (a) bad signature -> 401, no Set-Cookie
            HttpResponse<String> badSigRes = sendRaw(path, "sha256=000000", "ping", "del-bad-" + path.length(),
                    "application/json", payload, false);
            System.out.println("REAL_SERVER path=" + path + " case=bad_sig status=" + badSigRes.statusCode()
                    + " setCookie=" + badSigRes.headers().allValues("Set-Cookie"));
            assertThat(badSigRes.statusCode()).isEqualTo(401);
            assertThat(badSigRes.headers().allValues("Set-Cookie")).isEmpty();

            // (b) missing X-Hub-Signature-256 -> 401, no Set-Cookie
            HttpResponse<String> missingSigRes = sendRaw(path, null, "ping", "del-miss-" + path.length(),
                    "application/json", payload, false);
            System.out.println("REAL_SERVER path=" + path + " case=missing_sig status=" + missingSigRes.statusCode()
                    + " setCookie=" + missingSigRes.headers().allValues("Set-Cookie"));
            assertThat(missingSigRes.statusCode()).isEqualTo(401);
            assertThat(missingSigRes.headers().allValues("Set-Cookie")).isEmpty();

            // (c) valid signature for harmless unknown installation -> 200 or 202, no Set-Cookie
            HttpResponse<String> validRes = sendRaw(path, validSig, "ping", "del-ok-" + path.length(),
                    "application/json", payload, false);
            System.out.println("REAL_SERVER path=" + path + " case=valid_sig status=" + validRes.statusCode()
                    + " setCookie=" + validRes.headers().allValues("Set-Cookie"));
            assertThat(validRes.statusCode()).isIn(200, 202);
            assertThat(validRes.headers().allValues("Set-Cookie")).isEmpty();
        }

        // //api/github/webhook is rejected by Spring Security StrictHttpFirewall (400) before any filter chain, no Set-Cookie
        for (String caseName : List.of("bad_sig", "missing_sig", "valid_sig")) {
            String sig = switch (caseName) {
                case "bad_sig" -> "sha256=000000";
                case "missing_sig" -> null;
                default -> validSig;
            };
            HttpResponse<String> doubleSlashRes = sendRaw("//api/github/webhook", sig, "ping", "del-ds-" + caseName,
                    "application/json", payload, false);
            System.out.println("REAL_SERVER path=//api/github/webhook case=" + caseName + " status="
                    + doubleSlashRes.statusCode() + " setCookie=" + doubleSlashRes.headers().allValues("Set-Cookie"));
            assertThat(doubleSlashRes.statusCode()).isEqualTo(400);
            assertThat(doubleSlashRes.headers().allValues("Set-Cookie")).isEmpty();
        }

        // Missing X-GitHub-Event or X-GitHub-Delivery -> 400, no Set-Cookie
        HttpResponse<String> missingHeaders = sendRaw("/api/github/webhook", validSig, null, null,
                "application/json", payload, false);
        System.out.println("REAL_SERVER path=/api/github/webhook case=missing_gh_headers status="
                + missingHeaders.statusCode() + " setCookie=" + missingHeaders.headers().allValues("Set-Cookie"));
        assertThat(missingHeaders.statusCode()).isEqualTo(400);
        assertThat(missingHeaders.headers().allValues("Set-Cookie")).isEmpty();

        // Content-Type with charset + X-Forwarded-* headers -> 200/202, no Set-Cookie
        HttpResponse<String> charsetForwarded = sendRaw("/api/github/webhook", validSig, "ping", "del-charset-fwd",
                "application/json; charset=utf-8", payload, true);
        System.out.println("REAL_SERVER path=/api/github/webhook case=charset_forwarded status="
                + charsetForwarded.statusCode() + " setCookie=" + charsetForwarded.headers().allValues("Set-Cookie"));
        assertThat(charsetForwarded.statusCode()).isIn(200, 202);
        assertThat(charsetForwarded.headers().allValues("Set-Cookie")).isEmpty();
    }

    private HttpResponse<String> sendRaw(
            String path,
            String signature,
            String event,
            String delivery,
            String contentType,
            byte[] body,
            boolean withForwarded
    ) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        if (signature != null) {
            builder.header("X-Hub-Signature-256", signature);
        }
        if (event != null) {
            builder.header("X-GitHub-Event", event);
        }
        if (delivery != null) {
            builder.header("X-GitHub-Delivery", delivery);
        }
        if (withForwarded) {
            builder.header("X-Forwarded-Proto", "https");
            builder.header("X-Forwarded-Host", "rollcall-papo.onrender.com");
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String sign(byte[] rawBody) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(rawBody));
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
