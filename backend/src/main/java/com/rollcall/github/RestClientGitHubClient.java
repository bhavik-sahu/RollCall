package com.rollcall.github;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class RestClientGitHubClient implements GitHubClient {

    private static final Logger log = LoggerFactory.getLogger(RestClientGitHubClient.class);
    private static final int PER_PAGE = 100;
    private static final int MAX_PAGES = 20;
    private static final Duration REFRESH_BUFFER = Duration.ofMinutes(5);
    private static final String GITHUB_ACCEPT = "application/vnd.github+json";

    private final RestClient apiClient;
    private final RestClient webClient;
    private final GitHubProperties properties;
    private final GitHubAppJwtProvider jwtProvider;
    private final Clock clock;
    private final ConcurrentHashMap<Long, CachedToken> tokenCache = new ConcurrentHashMap<>();

    @Autowired
    public RestClientGitHubClient(
            RestClient.Builder restClientBuilder,
            GitHubProperties properties,
            GitHubAppJwtProvider jwtProvider
    ) {
        this(restClientBuilder, properties, jwtProvider, Clock.systemUTC());
    }

    RestClientGitHubClient(
            RestClient.Builder restClientBuilder,
            GitHubProperties properties,
            GitHubAppJwtProvider jwtProvider,
            Clock clock
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(15));

        this.apiClient = restClientBuilder.clone()
                .baseUrl(stripTrailingSlash(properties.apiBaseUrl()))
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.ACCEPT, GITHUB_ACCEPT)
                .build();
        this.webClient = restClientBuilder.clone()
                .baseUrl(stripTrailingSlash(properties.webBaseUrl()))
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
        this.properties = properties;
        this.jwtProvider = jwtProvider;
        this.clock = clock;
    }

    @Override
    public GitHubInstallationInfo getInstallation(long installationId) {
        String appJwt = jwtProvider.createAppJwt();
        try {
            ResponseEntity<InstallationPayload> response = apiClient.get()
                    .uri("/app/installations/{id}", installationId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + appJwt)
                    .retrieve()
                    .toEntity(InstallationPayload.class);
            logRateLimit(response.getHeaders());
            InstallationPayload body = response.getBody();
            if (body == null || body.account() == null) {
                throw new GitHubInstallationUnavailableException("GitHub installation payload missing");
            }
            return body.toDomain();
        } catch (HttpClientErrorException ex) {
            throw mapInstallationHttpError(ex);
        }
    }

    @Override
    public List<GitHubRepoInfo> listInstallationRepositories(long installationId) {
        try {
            return fetchInstallationReposWithToken(installationId);
        } catch (HttpClientErrorException.Unauthorized ex) {
            // Drop cached token and retry exactly once on 401
            tokenCache.remove(installationId);
            try {
                return fetchInstallationReposWithToken(installationId);
            } catch (HttpClientErrorException retryEx) {
                throw mapInstallationHttpError(retryEx);
            }
        } catch (HttpClientErrorException ex) {
            throw mapInstallationHttpError(ex);
        }
    }

    @Override
    public String exchangeUserCode(String code) {
        ResponseEntity<AccessTokenResponse> response = webClient.post()
                .uri("/login/oauth/access_token")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "client_id", properties.app().clientId(),
                        "client_secret", properties.app().clientSecret(),
                        "code", code
                ))
                .retrieve()
                .toEntity(AccessTokenResponse.class);
        AccessTokenResponse body = response.getBody();
        if (body == null || body.accessToken() == null || body.accessToken().isBlank()) {
            throw new IllegalStateException("GitHub OAuth code exchange returned no access token");
        }
        return body.accessToken();
    }

    @Override
    public List<GitHubInstallationInfo> listUserInstallations(String userToken) {
        List<GitHubInstallationInfo> result = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            final int currentPage = page;
            ResponseEntity<UserInstallationsPage> response = apiClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/user/installations")
                            .queryParam("per_page", PER_PAGE)
                            .queryParam("page", currentPage)
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                    .retrieve()
                    .toEntity(UserInstallationsPage.class);
            logRateLimit(response.getHeaders());
            UserInstallationsPage body = response.getBody();
            List<InstallationPayload> items = body != null && body.installations() != null
                    ? body.installations()
                    : List.of();
            for (InstallationPayload item : items) {
                if (item != null && item.account() != null) {
                    result.add(item.toDomain());
                }
            }
            if (items.size() < PER_PAGE) {
                break;
            }
        }
        return result;
    }

    private List<GitHubRepoInfo> fetchInstallationReposWithToken(long installationId) {
        List<GitHubRepoInfo> result = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            final int currentPage = page;
            String token = getInstallationToken(installationId);
            ResponseEntity<InstallationReposPage> response = apiClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/installation/repositories")
                            .queryParam("per_page", PER_PAGE)
                            .queryParam("page", currentPage)
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .toEntity(InstallationReposPage.class);
            logRateLimit(response.getHeaders());
            InstallationReposPage body = response.getBody();
            List<RepoPayload> items = body != null && body.repositories() != null
                    ? body.repositories()
                    : List.of();
            for (RepoPayload item : items) {
                if (item != null) {
                    result.add(new GitHubRepoInfo(
                            item.id(),
                            item.fullName(),
                            item.isPrivate(),
                            item.defaultBranch() != null ? item.defaultBranch() : "main"
                    ));
                }
            }
            if (items.size() < PER_PAGE) {
                break;
            }
        }
        return result;
    }

    String getInstallationToken(long installationId) {
        Instant now = clock.instant();
        CachedToken cached = tokenCache.get(installationId);
        if (cached != null && cached.expiresAt().minus(REFRESH_BUFFER).isAfter(now)) {
            return cached.token();
        }
        CachedToken refreshed = tokenCache.compute(installationId, (id, existing) -> {
            Instant checkNow = clock.instant();
            if (existing != null && existing.expiresAt().minus(REFRESH_BUFFER).isAfter(checkNow)) {
                return existing;
            }
            return requestInstallationToken(id);
        });
        return refreshed.token();
    }

    private CachedToken requestInstallationToken(long installationId) {
        String appJwt = jwtProvider.createAppJwt();
        try {
            ResponseEntity<InstallationTokenPayload> response = apiClient.post()
                    .uri("/app/installations/{id}/access_tokens", installationId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + appJwt)
                    .retrieve()
                    .toEntity(InstallationTokenPayload.class);
            logRateLimit(response.getHeaders());
            InstallationTokenPayload body = response.getBody();
            if (body == null || body.token() == null || body.token().isBlank()) {
                throw new GitHubInstallationUnavailableException("GitHub returned empty installation token");
            }
            Instant expiresAt = body.expiresAt() != null
                    ? Instant.parse(body.expiresAt())
                    : clock.instant().plus(Duration.ofHours(1));
            return new CachedToken(body.token(), expiresAt);
        } catch (HttpClientErrorException ex) {
            throw mapInstallationHttpError(ex);
        }
    }

    private static RuntimeException mapInstallationHttpError(HttpClientErrorException ex) {
        HttpStatusCode status = ex.getStatusCode();
        int code = status.value();
        if (code == 401 || code == 403 || code == 404) {
            return new GitHubInstallationUnavailableException("GitHub installation unavailable (HTTP " + code + ")");
        }
        return new IllegalStateException("GitHub API error (HTTP " + code + ")");
    }

    private static void logRateLimit(HttpHeaders headers) {
        if (log.isDebugEnabled()) {
            String remaining = headers.getFirst("X-RateLimit-Remaining");
            String reset = headers.getFirst("X-RateLimit-Reset");
            if (remaining != null || reset != null) {
                log.debug("GitHub rate limit: remaining={}, reset={}", remaining, reset);
            }
        }
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private record CachedToken(String token, Instant expiresAt) {
    }

    private record InstallationTokenPayload(
            String token,
            @JsonProperty("expires_at") String expiresAt
    ) {
    }

    private record AccessTokenResponse(
            @JsonProperty("access_token") String accessToken
    ) {
    }

    private record InstallationPayload(
            long id,
            AccountPayload account,
            @JsonProperty("repository_selection") String repositorySelection
    ) {
        GitHubInstallationInfo toDomain() {
            return new GitHubInstallationInfo(
                    id,
                    account.login(),
                    account.id(),
                    account.type(),
                    repositorySelection != null ? repositorySelection : "selected"
            );
        }
    }

    private record AccountPayload(long id, String login, String type) {
    }

    private record UserInstallationsPage(List<InstallationPayload> installations) {
    }

    private record InstallationReposPage(List<RepoPayload> repositories) {
    }

    private record RepoPayload(
            long id,
            @JsonProperty("full_name") String fullName,
            @JsonProperty("private") boolean isPrivate,
            @JsonProperty("default_branch") String defaultBranch
    ) {
    }
}
