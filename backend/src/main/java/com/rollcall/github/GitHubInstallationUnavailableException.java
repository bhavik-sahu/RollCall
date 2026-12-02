package com.rollcall.github;

public class GitHubInstallationUnavailableException extends RuntimeException {

    public static final String CODE = "INSTALLATION_UNAVAILABLE";

    public GitHubInstallationUnavailableException(String message) {
        super(message);
    }

    public GitHubInstallationUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
