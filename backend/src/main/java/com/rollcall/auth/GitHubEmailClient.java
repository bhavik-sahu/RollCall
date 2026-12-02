package com.rollcall.auth;

import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class GitHubEmailClient {

    private static final Logger log = LoggerFactory.getLogger(GitHubEmailClient.class);
    private static final String GITHUB_EMAILS_URL = "https://api.github.com/user/emails";

    private final RestClient restClient;

    @Autowired
    public GitHubEmailClient(RestClient.Builder restClientBuilder) {
        this(restClientBuilder.baseUrl(GITHUB_EMAILS_URL).build());
    }

    GitHubEmailClient(RestClient restClient) {
        this.restClient = restClient;
    }

    /**
     * Fetches the primary verified email from GitHub /user/emails using the in-memory login access token.
     * Returns empty if the call fails or no primary+verified email is present.
     */
    public Optional<String> fetchPrimaryVerifiedEmail(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            return Optional.empty();
        }
        try {
            List<GitHubEmail> emails = restClient.get()
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });

            if (emails == null) {
                return Optional.empty();
            }

            return emails.stream()
                    .filter(e -> e != null && e.primary() && e.verified() && e.email() != null && !e.email().isBlank())
                    .map(GitHubEmail::email)
                    .findFirst();
        } catch (Exception ex) {
            log.warn("Failed to fetch primary verified email from GitHub /user/emails; continuing with null email: {}",
                    ex.getMessage());
            return Optional.empty();
        }
    }

    public record GitHubEmail(String email, boolean primary, boolean verified) {
    }
}
