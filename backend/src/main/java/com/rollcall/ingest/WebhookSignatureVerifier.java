package com.rollcall.ingest;

import com.rollcall.github.GitHubProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class WebhookSignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final String PREFIX = "sha256=";

    private final byte[] secretBytes;

    public WebhookSignatureVerifier(GitHubProperties properties) {
        this.secretBytes = properties.app().webhookSecret().getBytes(StandardCharsets.UTF_8);
    }

    public boolean isValid(String signatureHeader, byte[] rawBody) {
        if (signatureHeader == null || !signatureHeader.startsWith(PREFIX) || rawBody == null) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(secretBytes, HMAC_SHA256));
            byte[] expectedDigest = mac.doFinal(rawBody);
            String expectedHeader = PREFIX + HexFormat.of().formatHex(expectedDigest);

            return MessageDigest.isEqual(
                    expectedHeader.getBytes(StandardCharsets.UTF_8),
                    signatureHeader.getBytes(StandardCharsets.UTF_8)
            );
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Failed to verify webhook signature", e);
        }
    }
}
