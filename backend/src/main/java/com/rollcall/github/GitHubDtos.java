package com.rollcall.github;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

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
            String lastError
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
