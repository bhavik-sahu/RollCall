package com.rollcall.github;

/**
 * Thrown when a repository-scoped GitHub API call fails with a repo-level error
 * (403 forbidden without rate-limit headers, 404 not found, or 409 empty repository).
 */
public class GitHubRepoAccessException extends RuntimeException {

    public static final String REPO_FORBIDDEN = "REPO_FORBIDDEN";
    public static final String REPO_NOT_FOUND = "REPO_NOT_FOUND";
    public static final String REPO_EMPTY = "REPO_EMPTY";

    private final String repoFullName;
    private final String code;

    public GitHubRepoAccessException(String repoFullName, String code) {
        super("GitHub repository access failed (" + code + ")");
        this.repoFullName = repoFullName;
        this.code = code;
    }

    public String getRepoFullName() {
        return repoFullName;
    }

    public String getCode() {
        return code;
    }
}
