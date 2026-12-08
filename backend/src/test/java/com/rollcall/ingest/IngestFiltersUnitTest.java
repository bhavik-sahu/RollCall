package com.rollcall.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import com.rollcall.github.GitHubProperties;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class IngestFiltersUnitTest {

    private final IngestProperties ingestProps = new IngestProperties(
            5,
            30,
            30,
            26_214_400,
            14,
            90,
            30,
            500,
            100,
            100,
            48,
            List.of("package-lock.json", "yarn.lock", "pnpm-lock.yaml", "Cargo.lock", "go.sum", "poetry.lock", "*.min.js", "dist/", "build/")
    );
    private final IngestFilters filters = new IngestFilters(ingestProps);

    @Test
    void filtersBotsMergeCommitsAndLockfiles() {
        assertThat(filters.isBotAuthor("Bot", "dependabot")).isTrue();
        assertThat(filters.isBotAuthor("User", "renovate[bot]")).isTrue();
        assertThat(filters.isBotAuthor("User", "alice")).isFalse();

        assertThat(filters.isMergeCommit(2)).isTrue();
        assertThat(filters.isMergeCommit(1)).isFalse();

        assertThat(filters.isOnlyIgnoredFiles(List.of("package-lock.json", "dist/bundle.js", "web/app.min.js"))).isTrue();
        assertThat(filters.isOnlyIgnoredFiles(List.of("build/index.js", "frontend/yarn.lock"))).isTrue();
        assertThat(filters.isOnlyIgnoredFiles(List.of("package-lock.json", "src/Main.java"))).isFalse();
        assertThat(filters.isOnlyIgnoredFiles(List.of())).isFalse();
    }

    @Test
    void truncatesMessageSubjectToFirstLineAndMaxLength() {
        assertThat(filters.firstLineTruncated("feat: add webhook\n\nBody details here", 200))
                .isEqualTo("feat: add webhook");
        String longLine = "a".repeat(250);
        assertThat(filters.firstLineTruncated(longLine, 200)).hasSize(200);
        assertThat(filters.truncate("x".repeat(350), 300)).hasSize(300);
    }

    @Test
    void verifiesHmacSha256SignaturesInConstantTime() throws Exception {
        GitHubProperties props = new GitHubProperties(
                "https://api.github.com",
                "https://github.com",
                new GitHubProperties.App("1", "slug", "cid", "csec", "pem", "whsec_test_123")
        );
        WebhookSignatureVerifier verifier = new WebhookSignatureVerifier(props);
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("whsec_test_123".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sig = "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload));

        assertThat(verifier.isValid(sig, payload)).isTrue();
        assertThat(verifier.isValid("sha256=deadbeef", payload)).isFalse();
        assertThat(verifier.isValid(null, payload)).isFalse();
        assertThat(verifier.isValid(sig, "{\"action\":\"closed\"}".getBytes(StandardCharsets.UTF_8))).isFalse();
    }
}
