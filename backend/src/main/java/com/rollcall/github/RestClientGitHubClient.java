package com.rollcall.github;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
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
    private static final Duration DIAGNOSTICS_CACHE_TTL = Duration.ofSeconds(60);
    private static final String GITHUB_ACCEPT = "application/vnd.github+json";

    private final RestClient apiClient;
    private final RestClient webClient;
    private final GitHubProperties properties;
    private final GitHubAppJwtProvider jwtProvider;
    private final Clock clock;
    private final ConcurrentHashMap<Long, CachedToken> tokenCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, CachedDiagnostics> diagnosticsCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> lastRateLimitRemaining = new ConcurrentHashMap<>();
    private final ThreadLocal<AtomicInteger> apiCallCounter = new ThreadLocal<>();

    public RestClientGitHubClient(
            RestClient.Builder restClientBuilder,
            GitHubProperties properties,
            GitHubAppJwtProvider jwtProvider
    ) {
        this(restClientBuilder, properties, jwtProvider, Clock.systemUTC());
    }

    @Autowired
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
            recordApiCall();
            ResponseEntity<InstallationPayload> response = apiClient.get()
                    .uri("/app/installations/{id}", installationId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + appJwt)
                    .retrieve()
                    .toEntity(InstallationPayload.class);
            recordRateLimit(installationId, response.getHeaders());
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
    public Optional<GitHubInstallationDiagnostics> getInstallationDiagnostics(long installationId) {
        Instant now = clock.instant();
        CachedDiagnostics cached = diagnosticsCache.get(installationId);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return Optional.of(cached.diagnostics());
        }
        String appJwt = jwtProvider.createAppJwt();
        try {
            recordApiCall();
            ResponseEntity<InstallationPayload> response = apiClient.get()
                    .uri("/app/installations/{id}", installationId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + appJwt)
                    .retrieve()
                    .toEntity(InstallationPayload.class);
            recordRateLimit(installationId, response.getHeaders());
            InstallationPayload body = response.getBody();
            if (body == null) {
                return Optional.empty();
            }
            GitHubInstallationDiagnostics diagnostics = body.toDiagnostics();
            diagnosticsCache.put(installationId, new CachedDiagnostics(diagnostics, now.plus(DIAGNOSTICS_CACHE_TTL)));
            return Optional.of(diagnostics);
        } catch (Exception ex) {
            log.warn("Failed to fetch GitHub installation diagnostics: {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void beginApiCallCount() {
        apiCallCounter.set(new AtomicInteger(0));
    }

    @Override
    public int currentApiCallCount() {
        AtomicInteger counter = apiCallCounter.get();
        return counter != null ? counter.get() : 0;
    }

    @Override
    public void endApiCallCount() {
        apiCallCounter.remove();
    }

    private void recordApiCall() {
        AtomicInteger counter = apiCallCounter.get();
        if (counter != null) {
            counter.incrementAndGet();
        }
    }

    @Override
    public List<GitHubRepoInfo> listInstallationRepositories(long installationId) {
        return executeWithInstallationToken(installationId, token -> {
            List<GitHubRepoInfo> result = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES; page++) {
                final int currentPage = page;
                recordApiCall();
                ResponseEntity<InstallationReposPage> response = apiClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/installation/repositories")
                                .queryParam("per_page", PER_PAGE)
                                .queryParam("page", currentPage)
                                .build())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toEntity(InstallationReposPage.class);
                recordRateLimit(installationId, response.getHeaders());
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
        });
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

    @Override
    public List<GitHubPullRequestInfo> listPullRequests(
            long installationId,
            String fullName,
            Instant updatedSince,
            int maxPrs
    ) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            List<GitHubPullRequestInfo> result = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES && result.size() < maxPrs; page++) {
                final int currentPage = page;
                recordApiCall();
                ResponseEntity<List<PullRequestPayload>> response = apiClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/repos/{owner}/{repo}/pulls")
                                .queryParam("state", "all")
                                .queryParam("sort", "updated")
                                .queryParam("direction", "desc")
                                .queryParam("per_page", PER_PAGE)
                                .queryParam("page", currentPage)
                                .build(ownerRepo[0], ownerRepo[1]))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toEntity(new ParameterizedTypeReference<>() {
                        });
                recordRateLimit(installationId, response.getHeaders());
                List<PullRequestPayload> items = response.getBody() != null ? response.getBody() : List.of();
                boolean reachedCutoff = false;
                for (PullRequestPayload item : items) {
                    if (item == null) {
                        continue;
                    }
                    Instant updatedAt = parseInstant(item.updatedAt());
                    if (updatedSince != null && updatedAt != null && updatedAt.isBefore(updatedSince)) {
                        reachedCutoff = true;
                        break;
                    }
                    result.add(item.toDomain());
                    if (result.size() >= maxPrs) {
                        break;
                    }
                }
                if (reachedCutoff || items.size() < PER_PAGE) {
                    break;
                }
            }
            return result;
        });
    }

    @Override
    public GitHubPullRequestInfo getPullRequest(long installationId, String fullName, int number) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            recordApiCall();
            ResponseEntity<PullRequestPayload> response = apiClient.get()
                    .uri("/repos/{owner}/{repo}/pulls/{number}", ownerRepo[0], ownerRepo[1], number)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .toEntity(PullRequestPayload.class);
            recordRateLimit(installationId, response.getHeaders());
            PullRequestPayload body = response.getBody();
            if (body == null) {
                throw new IllegalStateException("GitHub PR response was empty");
            }
            return body.toDomain();
        });
    }

    @Override
    public List<GitHubReviewInfo> listPullRequestReviews(long installationId, String fullName, int number) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            List<GitHubReviewInfo> result = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES; page++) {
                final int currentPage = page;
                recordApiCall();
                ResponseEntity<List<ReviewPayload>> response = apiClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/repos/{owner}/{repo}/pulls/{number}/reviews")
                                .queryParam("per_page", PER_PAGE)
                                .queryParam("page", currentPage)
                                .build(ownerRepo[0], ownerRepo[1], number))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toEntity(new ParameterizedTypeReference<>() {
                        });
                recordRateLimit(installationId, response.getHeaders());
                List<ReviewPayload> items = response.getBody() != null ? response.getBody() : List.of();
                for (ReviewPayload item : items) {
                    if (item != null) {
                        result.add(item.toDomain());
                    }
                }
                if (items.size() < PER_PAGE) {
                    break;
                }
            }
            return result;
        });
    }

    @Override
    public List<GitHubCommitInfo> listCommits(
            long installationId,
            String fullName,
            Instant since,
            int maxCommits
    ) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            List<GitHubCommitInfo> result = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES && result.size() < maxCommits; page++) {
                final int currentPage = page;
                recordApiCall();
                ResponseEntity<List<CommitListPayload>> response = apiClient.get()
                        .uri(uriBuilder -> {
                            var builder = uriBuilder
                                    .path("/repos/{owner}/{repo}/commits")
                                    .queryParam("per_page", PER_PAGE)
                                    .queryParam("page", currentPage);
                            if (since != null) {
                                builder.queryParam("since", since.toString());
                            }
                            return builder.build(ownerRepo[0], ownerRepo[1]);
                        })
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toEntity(new ParameterizedTypeReference<>() {
                        });
                recordRateLimit(installationId, response.getHeaders());
                List<CommitListPayload> items = response.getBody() != null ? response.getBody() : List.of();
                for (CommitListPayload item : items) {
                    if (item != null) {
                        result.add(item.toDomain());
                        if (result.size() >= maxCommits) {
                            break;
                        }
                    }
                }
                if (items.size() < PER_PAGE) {
                    break;
                }
            }
            return result;
        });
    }

    @Override
    public List<String> getCommitFilePaths(long installationId, String fullName, String sha) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            recordApiCall();
            ResponseEntity<CommitListPayload> response = apiClient.get()
                    .uri("/repos/{owner}/{repo}/commits/{sha}", ownerRepo[0], ownerRepo[1], sha)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .toEntity(CommitListPayload.class);
            recordRateLimit(installationId, response.getHeaders());
            CommitListPayload body = response.getBody();
            if (body == null || body.files() == null) {
                return List.of();
            }
            return body.files().stream()
                    .map(CommitFilePayload::filename)
                    .filter(f -> f != null && !f.isBlank())
                    .toList();
        });
    }

    @Override
    public List<GitHubIssueInfo> listIssues(
            long installationId,
            String fullName,
            Instant since,
            int maxIssues
    ) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            List<GitHubIssueInfo> result = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES && result.size() < maxIssues; page++) {
                final int currentPage = page;
                recordApiCall();
                ResponseEntity<List<IssuePayload>> response = apiClient.get()
                        .uri(uriBuilder -> {
                            var builder = uriBuilder
                                    .path("/repos/{owner}/{repo}/issues")
                                    .queryParam("state", "all")
                                    .queryParam("per_page", PER_PAGE)
                                    .queryParam("page", currentPage);
                            if (since != null) {
                                builder.queryParam("since", since.toString());
                            }
                            return builder.build(ownerRepo[0], ownerRepo[1]);
                        })
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toEntity(new ParameterizedTypeReference<>() {
                        });
                recordRateLimit(installationId, response.getHeaders());
                List<IssuePayload> items = response.getBody() != null ? response.getBody() : List.of();
                for (IssuePayload item : items) {
                    if (item != null && item.pullRequest() == null) {
                        result.add(item.toDomain());
                        if (result.size() >= maxIssues) {
                            break;
                        }
                    }
                }
                if (items.size() < PER_PAGE) {
                    break;
                }
            }
            return result;
        });
    }

    @Override
    public List<GitHubCheckRunInfo> listCheckRunsForRef(long installationId, String fullName, String sha) {
        String[] ownerRepo = splitFullName(fullName);
        return executeRepoWithInstallationToken(installationId, fullName, token -> {
            List<GitHubCheckRunInfo> result = new ArrayList<>();
            for (int page = 1; page <= MAX_PAGES; page++) {
                final int currentPage = page;
                recordApiCall();
                ResponseEntity<CheckRunsPage> response = apiClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/repos/{owner}/{repo}/commits/{ref}/check-runs")
                                .queryParam("per_page", PER_PAGE)
                                .queryParam("page", currentPage)
                                .build(ownerRepo[0], ownerRepo[1], sha))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve()
                        .toEntity(CheckRunsPage.class);
                recordRateLimit(installationId, response.getHeaders());
                CheckRunsPage body = response.getBody();
                List<CheckRunPayload> items = body != null && body.checkRuns() != null
                        ? body.checkRuns()
                        : List.of();
                for (CheckRunPayload item : items) {
                    if (item != null) {
                        result.add(item.toDomain(sha));
                    }
                }
                if (items.size() < PER_PAGE) {
                    break;
                }
            }
            return result;
        });
    }

    @Override
    public OptionalInt getLastRateLimitRemaining(long installationId) {
        Integer val = lastRateLimitRemaining.get(installationId);
        return val != null ? OptionalInt.of(val) : OptionalInt.empty();
    }

    private <T> T executeWithInstallationToken(long installationId, Function<String, T> action) {
        try {
            return action.apply(getInstallationToken(installationId));
        } catch (HttpClientErrorException.Unauthorized ex) {
            tokenCache.remove(installationId);
            try {
                return action.apply(getInstallationToken(installationId));
            } catch (HttpClientErrorException retryEx) {
                throw mapInstallationHttpError(retryEx);
            }
        } catch (HttpClientErrorException ex) {
            throw mapInstallationHttpError(ex);
        }
    }

    private <T> T executeRepoWithInstallationToken(long installationId, String fullName, Function<String, T> action) {
        try {
            return action.apply(getInstallationToken(installationId));
        } catch (HttpClientErrorException.Unauthorized ex) {
            tokenCache.remove(installationId);
            try {
                return action.apply(getInstallationToken(installationId));
            } catch (HttpClientErrorException retryEx) {
                throw mapRepoHttpError(fullName, retryEx);
            }
        } catch (HttpClientErrorException ex) {
            throw mapRepoHttpError(fullName, ex);
        }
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
            recordApiCall();
            ResponseEntity<InstallationTokenPayload> response = apiClient.post()
                    .uri("/app/installations/{id}/access_tokens", installationId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + appJwt)
                    .retrieve()
                    .toEntity(InstallationTokenPayload.class);
            recordRateLimit(installationId, response.getHeaders());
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
        HttpHeaders headers = ex.getResponseHeaders();

        if (code == 429) {
            return new GitHubRateLimitException("GitHub rate limit exceeded (HTTP 429)");
        }
        if (code == 403) {
            if (isRateLimited403(headers)) {
                return new GitHubRateLimitException("GitHub rate limit exceeded (HTTP 403)");
            }
            return new GitHubInstallationUnavailableException("GitHub installation unavailable (HTTP 403)");
        }
        if (code == 401 || code == 404) {
            return new GitHubInstallationUnavailableException("GitHub installation unavailable (HTTP " + code + ")");
        }
        return new IllegalStateException("GitHub API error (HTTP " + code + ")");
    }

    private static RuntimeException mapRepoHttpError(String fullName, HttpClientErrorException ex) {
        HttpStatusCode status = ex.getStatusCode();
        int code = status.value();
        HttpHeaders headers = ex.getResponseHeaders();

        if (code == 429) {
            return new GitHubRateLimitException("GitHub rate limit exceeded (HTTP 429)");
        }
        if (code == 403) {
            if (isRateLimited403(headers)) {
                return new GitHubRateLimitException("GitHub rate limit exceeded (HTTP 403)");
            }
            return new GitHubRepoAccessException(fullName, GitHubRepoAccessException.REPO_FORBIDDEN);
        }
        if (code == 404) {
            return new GitHubRepoAccessException(fullName, GitHubRepoAccessException.REPO_NOT_FOUND);
        }
        if (code == 409) {
            return new GitHubRepoAccessException(fullName, GitHubRepoAccessException.REPO_EMPTY);
        }
        if (code == 401) {
            return new GitHubInstallationUnavailableException("GitHub installation unavailable (HTTP 401)");
        }
        return new IllegalStateException("GitHub API error (HTTP " + code + ")");
    }

    private static boolean isRateLimited403(HttpHeaders headers) {
        if (headers == null) {
            return false;
        }
        String retryAfter = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (retryAfter != null && !retryAfter.isBlank()) {
            return true;
        }
        String remaining = headers.getFirst("X-RateLimit-Remaining");
        return "0".equals(remaining != null ? remaining.trim() : null);
    }

    private void recordRateLimit(long installationId, HttpHeaders headers) {
        logRateLimit(headers);
        String remaining = headers.getFirst("X-RateLimit-Remaining");
        if (remaining != null && !remaining.isBlank()) {
            try {
                lastRateLimitRemaining.put(installationId, Integer.parseInt(remaining.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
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

    private static String[] splitFullName(String fullName) {
        String[] parts = fullName.split("/", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid repo full_name: " + fullName);
        }
        return parts;
    }

    private static Instant parseInstant(String iso) {
        return (iso != null && !iso.isBlank()) ? Instant.parse(iso) : null;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private record CachedToken(String token, Instant expiresAt) {
    }

    private record CachedDiagnostics(GitHubInstallationDiagnostics diagnostics, Instant expiresAt) {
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
            @JsonProperty("repository_selection") String repositorySelection,
            @JsonProperty("permissions") Map<String, String> permissions,
            @JsonProperty("events") List<String> events,
            @JsonProperty("suspended_at") String suspendedAt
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

        GitHubInstallationDiagnostics toDiagnostics() {
            return new GitHubInstallationDiagnostics(
                    id,
                    repositorySelection != null ? repositorySelection : "selected",
                    permissions != null ? Map.copyOf(permissions) : Map.of(),
                    events != null ? List.copyOf(events) : List.of(),
                    parseInstant(suspendedAt)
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

    private record UserPayload(Long id, String login, String type) {
        GitHubUserRef toDomain() {
            return new GitHubUserRef(id, login, type);
        }
    }

    private record BranchRefPayload(String ref, String sha) {
    }

    private record PullRequestPayload(
            long id,
            int number,
            String title,
            String state,
            boolean draft,
            UserPayload user,
            BranchRefPayload base,
            BranchRefPayload head,
            int additions,
            int deletions,
            @JsonProperty("changed_files") int changedFiles,
            @JsonProperty("created_at") String createdAt,
            @JsonProperty("updated_at") String updatedAt,
            @JsonProperty("closed_at") String closedAt,
            @JsonProperty("merged_at") String mergedAt,
            boolean merged,
            @JsonProperty("merged_by") UserPayload mergedBy
    ) {
        GitHubPullRequestInfo toDomain() {
            Instant mergedInstant = parseInstant(mergedAt);
            String resolvedState = (mergedInstant != null || merged) ? "merged" : (state != null ? state : "open");
            return new GitHubPullRequestInfo(
                    id,
                    number,
                    title != null ? title : "",
                    resolvedState,
                    draft,
                    user != null ? user.toDomain() : null,
                    base != null && base.ref() != null ? base.ref() : "",
                    head != null && head.ref() != null ? head.ref() : "",
                    head != null && head.sha() != null ? head.sha() : "",
                    additions,
                    deletions,
                    changedFiles,
                    parseInstant(createdAt),
                    parseInstant(updatedAt),
                    parseInstant(closedAt),
                    mergedInstant,
                    mergedBy != null ? mergedBy.login() : null
            );
        }
    }

    private record ReviewPayload(
            long id,
            UserPayload user,
            String state,
            @JsonProperty("submitted_at") String submittedAt
    ) {
        GitHubReviewInfo toDomain() {
            return new GitHubReviewInfo(
                    id,
                    user != null ? user.toDomain() : null,
                    state != null ? state.toUpperCase() : "COMMENTED",
                    parseInstant(submittedAt)
            );
        }
    }

    private record CommitDetailPayload(CommitAuthorPayload author, String message) {
    }

    private record CommitAuthorPayload(String name, String date) {
    }

    private record CommitParentPayload(String sha) {
    }

    private record CommitFilePayload(String filename) {
    }

    private record CommitListPayload(
            String sha,
            CommitDetailPayload commit,
            UserPayload author,
            List<CommitParentPayload> parents,
            List<CommitFilePayload> files
    ) {
        GitHubCommitInfo toDomain() {
            List<String> filesList = files != null
                    ? files.stream().map(CommitFilePayload::filename).toList()
                    : List.of();
            String authorName = commit != null && commit.author() != null && commit.author().name() != null
                    ? commit.author().name()
                    : (author != null && author.login() != null ? author.login() : "unknown");
            Instant committedAt = commit != null && commit.author() != null
                    ? parseInstant(commit.author().date())
                    : Instant.now();
            return new GitHubCommitInfo(
                    sha,
                    author != null ? author.toDomain() : null,
                    authorName,
                    commit != null && commit.message() != null ? commit.message() : "",
                    committedAt != null ? committedAt : Instant.now(),
                    parents != null ? parents.size() : 1,
                    filesList
            );
        }
    }

    private record LabelPayload(String name) {
    }

    private record IssuePayload(
            long id,
            int number,
            String title,
            String state,
            UserPayload user,
            List<UserPayload> assignees,
            List<LabelPayload> labels,
            @JsonProperty("created_at") String createdAt,
            @JsonProperty("updated_at") String updatedAt,
            @JsonProperty("closed_at") String closedAt,
            @JsonProperty("pull_request") Map<String, Object> pullRequest
    ) {
        GitHubIssueInfo toDomain() {
            List<String> assigneeLogins = assignees != null
                    ? assignees.stream().map(UserPayload::login).filter(l -> l != null && !l.isBlank()).toList()
                    : List.of();
            List<String> labelNames = labels != null
                    ? labels.stream().map(LabelPayload::name).filter(l -> l != null && !l.isBlank()).toList()
                    : List.of();
            return new GitHubIssueInfo(
                    id,
                    number,
                    title != null ? title : "",
                    state != null ? state : "open",
                    user != null ? user.toDomain() : null,
                    assigneeLogins,
                    labelNames,
                    parseInstant(createdAt),
                    parseInstant(updatedAt),
                    parseInstant(closedAt),
                    pullRequest != null
            );
        }
    }

    private record CheckRunsPage(@JsonProperty("check_runs") List<CheckRunPayload> checkRuns) {
    }

    private record CheckRunPayload(
            long id,
            @JsonProperty("head_sha") String headSha,
            String name,
            String status,
            String conclusion,
            @JsonProperty("completed_at") String completedAt,
            @JsonProperty("started_at") String startedAt
    ) {
        GitHubCheckRunInfo toDomain(String fallbackSha) {
            return new GitHubCheckRunInfo(
                    id,
                    headSha != null ? headSha : fallbackSha,
                    name != null ? name : "check",
                    status != null ? status : "queued",
                    conclusion,
                    parseInstant(completedAt),
                    parseInstant(startedAt)
            );
        }
    }
}
