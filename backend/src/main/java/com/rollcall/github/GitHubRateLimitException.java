package com.rollcall.github;

public class GitHubRateLimitException extends RuntimeException {

    public static final String CODE = "RATE_LIMITED";

    public GitHubRateLimitException(String message) {
        super(message);
    }
}
