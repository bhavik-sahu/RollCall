package com.rollcall.ingest;

import com.rollcall.ingest.GitHubWebhookService.ReceiveResult;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GitHubWebhookController {

    private static final Logger log = LoggerFactory.getLogger(GitHubWebhookController.class);

    private final WebhookSignatureVerifier signatureVerifier;
    private final GitHubWebhookService webhookService;
    private final IngestProperties properties;

    public GitHubWebhookController(
            WebhookSignatureVerifier signatureVerifier,
            GitHubWebhookService webhookService,
            IngestProperties properties
    ) {
        this.signatureVerifier = signatureVerifier;
        this.webhookService = webhookService;
        this.properties = properties;
    }

    @PostMapping({"/api/github/webhook", "/api/github/webhook/"})
    public ResponseEntity<Void> receiveWebhook(HttpServletRequest request) throws IOException {
        int maxBodyBytes = properties.webhookMaxBodyBytes();
        long declaredLength = request.getContentLengthLong();
        if (declaredLength > maxBodyBytes) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        byte[] rawBytes = readBoundedBytes(request.getInputStream(), maxBodyBytes);
        if (rawBytes == null) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        String signature = request.getHeader("X-Hub-Signature-256");
        if (!signatureVerifier.isValid(signature, rawBytes)) {
            log.warn("Rejected GitHub webhook: invalid signature");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String contentType = request.getContentType();
        if (contentType == null || !isJsonContentType(contentType)) {
            return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).build();
        }

        String eventType = request.getHeader("X-GitHub-Event");
        String deliveryId = request.getHeader("X-GitHub-Delivery");
        if (eventType == null || eventType.isBlank() || deliveryId == null || deliveryId.isBlank()) {
            return ResponseEntity.badRequest().build();
        }

        ReceiveResult result = webhookService.receiveWebhook(eventType.trim(), deliveryId.trim(), rawBytes);
        return switch (result) {
            case ACCEPTED -> ResponseEntity.accepted().build();
            case DUPLICATE, UNKNOWN_INSTALLATION -> ResponseEntity.ok().build();
            case BAD_PAYLOAD -> ResponseEntity.badRequest().build();
        };
    }

    private static boolean isJsonContentType(String contentType) {
        try {
            MediaType mediaType = MediaType.parseMediaType(contentType);
            return MediaType.APPLICATION_JSON.isCompatibleWith(mediaType);
        } catch (Exception ex) {
            return false;
        }
    }

    private static byte[] readBoundedBytes(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        while (true) {
            int toRead = Math.min(buffer.length, (maxBytes - total) + 1);
            int read = in.read(buffer, 0, toRead);
            if (read == -1) {
                break;
            }
            total += read;
            if (total > maxBytes) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }
}
