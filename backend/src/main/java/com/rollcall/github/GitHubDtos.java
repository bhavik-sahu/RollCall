package com.rollcall.github;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class GitHubDtos {

    private GitHubDtos() {
    }

    public record InstallUrlResponse(String url) {
    }

    public record InstallationStatusResponse(
            String status,
            String accountLogin,
            String accountType,
            String repositorySelection,
            String lastError,
            Map<String, String> grantedPermissions,
            Map<String, String> requiredPermissions,
            List<String> missingPermissions,
            List<String> subscribedEvents,
            List<String> requiredEvents,
            List<String> missingEvents,
            Instant suspendedAt,
            boolean diagnosticsAvailable
    ) {
    }

    public record DisconnectResponse(String status, String message) {
    }

    public record AvailableRepoResponse(
            long githubRepoId,
            String fullName,
            boolean isPrivate,
            String defaultBranch,
            boolean tracked
    ) {
    }

    public record UpdateTrackedReposRequest(
            @NotNull(message = "githubRepoIds is required")
            @Size(max = 200, message = "At most 200 repositories can be tracked at once")
            List<@NotNull Long> githubRepoIds
    ) {
    }

    public record TrackedRepoResponse(
            long githubRepoId,
            String fullName
    ) {
    }
}
