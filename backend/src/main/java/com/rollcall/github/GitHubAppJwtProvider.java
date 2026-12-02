package com.rollcall.github;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class GitHubAppJwtProvider {

    private static final String BEGIN_PKCS8 = "-----BEGIN PRIVATE KEY-----";
    private static final String END_PKCS8 = "-----END PRIVATE KEY-----";
    private static final String BEGIN_PKCS1 = "-----BEGIN RSA PRIVATE KEY-----";
    private static final String END_PKCS1 = "-----END RSA PRIVATE KEY-----";

    private final String appId;
    private final RSAPrivateKey privateKey;
    private final Clock clock;

    @Autowired
    public GitHubAppJwtProvider(GitHubProperties properties) {
        this(properties.app().id(), parsePemPrivateKey(properties.app().privateKeyBase64()), Clock.systemUTC());
    }

    GitHubAppJwtProvider(String appId, RSAPrivateKey privateKey, Clock clock) {
        this.appId = appId;
        this.privateKey = privateKey;
        this.clock = clock;
    }

    public String createAppJwt() {
        Instant now = clock.instant();
        Instant issuedAt = now.minusSeconds(60);
        Instant expiresAt = now.plusSeconds(9 * 60L);

        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT)
                .build();

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(appId)
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build();

        SignedJWT jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(new RSASSASigner(privateKey));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Failed to sign GitHub App JWT", e);
        }
    }

    static RSAPrivateKey parsePemPrivateKey(String base64Pem) {
        try {
            String pem = new String(Base64.getDecoder().decode(base64Pem.trim()), StandardCharsets.UTF_8).trim();
            boolean isPkcs1 = pem.contains(BEGIN_PKCS1);
            String stripped = pem
                    .replace(BEGIN_PKCS8, "")
                    .replace(END_PKCS8, "")
                    .replace(BEGIN_PKCS1, "")
                    .replace(END_PKCS1, "")
                    .replaceAll("\\s+", "");
            byte[] derBytes = Base64.getDecoder().decode(stripped);
            byte[] pkcs8Bytes = isPkcs1 ? wrapPkcs1InPkcs8(derBytes) : derBytes;
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return (RSAPrivateKey) keyFactory.generatePrivate(new PKCS8EncodedKeySpec(pkcs8Bytes));
        } catch (Exception e) {
            throw new IllegalStateException("Invalid GITHUB_APP_PRIVATE_KEY_BASE64 PEM", e);
        }
    }

    /**
     * Wraps a PKCS#1 RSAPrivateKey DER sequence inside a PKCS#8 PrivateKeyInfo envelope
     * so standard Java KeyFactory("RSA") can load both PKCS#1 and PKCS#8 keys without BouncyCastle.
     */
    private static byte[] wrapPkcs1InPkcs8(byte[] pkcs1Bytes) {
        byte[] version = new byte[]{0x02, 0x01, 0x00};
        byte[] rsaAlgId = new byte[]{
                0x30, 0x0d,
                0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01,
                0x05, 0x00
        };
        byte[] octetHeader = encodeDerLength(0x04, pkcs1Bytes.length);

        int innerLen = version.length + rsaAlgId.length + octetHeader.length + pkcs1Bytes.length;
        byte[] seqHeader = encodeDerLength(0x30, innerLen);

        ByteArrayOutputStream out = new ByteArrayOutputStream(seqHeader.length + innerLen);
        out.writeBytes(seqHeader);
        out.writeBytes(version);
        out.writeBytes(rsaAlgId);
        out.writeBytes(octetHeader);
        out.writeBytes(pkcs1Bytes);
        return out.toByteArray();
    }

    private static byte[] encodeDerLength(int tag, int length) {
        if (length < 128) {
            return new byte[]{(byte) tag, (byte) length};
        }
        int numBytes = 0;
        int tmp = length;
        while (tmp > 0) {
            numBytes++;
            tmp >>= 8;
        }
        byte[] result = new byte[2 + numBytes];
        result[0] = (byte) tag;
        result[1] = (byte) (0x80 | numBytes);
        for (int i = 0; i < numBytes; i++) {
            result[2 + numBytes - 1 - i] = (byte) ((length >> (8 * i)) & 0xFF);
        }
        return result;
    }
}
