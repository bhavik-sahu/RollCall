package com.rollcall;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RollCallIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rollcall_test")
            .withUsername("rollcall_test")
            .withPassword("rollcall_test");

    @DynamicPropertySource
    static void registerDatabaseProperties(DynamicPropertyRegistry registry) {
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
        registry.add("GITHUB_APP_PRIVATE_KEY_BASE64", RollCallIntegrationTest::generateFakeBase64Pem);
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
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void actuatorHealthIsUpWithDatabaseCheck() {
        ResponseEntity<Map> response = restTemplate.getForEntity("/actuator/health", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status")).isEqualTo("UP");

        @SuppressWarnings("unchecked")
        Map<String, Object> components = (Map<String, Object>) response.getBody().get("components");
        assertThat(components).containsKey("db");

        @SuppressWarnings("unchecked")
        Map<String, Object> db = (Map<String, Object>) components.get("db");
        assertThat(db.get("status")).isEqualTo("UP");
    }

    @Test
    void apiPingReturnsStatusAndUtcTimeWithoutSensitiveMetadata() {
        ResponseEntity<Map> response = restTemplate.getForEntity("/api/ping", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("status")).isEqualTo("UP");
        assertThat(response.getBody()).doesNotContainKeys("profile", "flywayVersion");

        String time = (String) response.getBody().get("time");
        assertThat(time).endsWith("Z");
        assertThat(Instant.parse(time)).isNotNull();
    }

    @Test
    void flywayBaselineMigrationAppliedAppInfoRowExists() {
        String value = jdbcTemplate.queryForObject(
                "SELECT value FROM app_info WHERE key = ?",
                String.class,
                "schema_version_note"
        );

        assertThat(value).isEqualTo("baseline");
    }
}
