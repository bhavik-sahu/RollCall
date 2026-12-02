package com.rollcall.github;

import java.util.List;

public interface GitHubClient {

    GitHubInstallationInfo getInstallation(long installationId);

    List<GitHubRepoInfo> listInstallationRepositories(long installationId);

    String exchangeUserCode(String code);

    List<GitHubInstallationInfo> listUserInstallations(String userToken);

    record GitHubInstallationInfo(
            long installationId,
            String accountLogin,
            long accountId,
            String accountType,
            String repositorySelection
    ) {
    }

    record GitHubRepoInfo(
            long githubRepoId,
            String fullName,
            boolean isPrivate,
            String defaultBranch
    ) {
    }
}
