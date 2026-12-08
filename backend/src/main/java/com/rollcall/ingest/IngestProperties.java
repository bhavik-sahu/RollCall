package com.rollcall.ingest;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "ingest")
public record IngestProperties(
        @Min(1) int maxAttempts,
        @Min(1) long backoffBaseSeconds,
        @Min(1) int sweepIntervalMinutes,
        @Min(1) int webhookMaxBodyBytes,
        @Min(1) int payloadRetentionDays,
        @Min(1) int webhookRetentionDays,
        @Min(1) int backfillDays,
        @Min(1) int backfillMaxPrsPerRepo,
        @Min(0) int backfillMaxCommitDetailCallsPerRepo,
        @Min(0) int backfillMinRateLimitRemaining,
        @Min(1) int reconcileHours,
        @NotEmpty List<String> ignoredLockfiles
) {
}
