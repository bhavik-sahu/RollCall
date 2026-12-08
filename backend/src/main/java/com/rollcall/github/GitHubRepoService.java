package com.rollcall.github;

import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.github.GitHubClient.GitHubRepoInfo;
import com.rollcall.github.GitHubDtos.AvailableRepoResponse;
import com.rollcall.github.GitHubDtos.TrackedRepoResponse;
import com.rollcall.ingest.BackfillService;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class GitHubRepoService {

    private final GitHubInstallationRepository installationRepository;
    private final GitHubRepoRepository repoRepository;
    private final GitHubInstallationService installationService;
    private final GitHubClient gitHubClient;
    private final BackfillService backfillService;

    public GitHubRepoService(
            GitHubInstallationRepository installationRepository,
            GitHubRepoRepository repoRepository,
            GitHubInstallationService installationService,
            GitHubClient gitHubClient,
            BackfillService backfillService
    ) {
        this.installationRepository = installationRepository;
        this.repoRepository = repoRepository;
        this.installationService = installationService;
        this.gitHubClient = gitHubClient;
        this.backfillService = backfillService;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public List<AvailableRepoResponse> listAvailableRepos(UUID workspaceId) {
        GitHubInstallation installation = installationRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("GitHub installation not found"));

        List<GitHubRepoInfo> liveRepos = fetchLiveReposOrMarkError(workspaceId, installation.getInstallationId());
        Map<Long, GitHubRepo> existingByRepoId = repoRepository
                .findAllByWorkspaceIdOrderByFullNameAsc(workspaceId)
                .stream()
                .collect(Collectors.toMap(GitHubRepo::getGithubRepoId, Function.identity()));

        return liveRepos.stream()
                .map(live -> {
                    GitHubRepo existing = existingByRepoId.get(live.githubRepoId());
                    boolean tracked = existing != null && existing.isTracked();
                    return new AvailableRepoResponse(
                            live.githubRepoId(),
                            live.fullName(),
                            live.isPrivate(),
                            live.defaultBranch(),
                            tracked
                    );
                })
                .toList();
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public List<TrackedRepoResponse> updateTrackedRepos(UUID workspaceId, List<Long> githubRepoIds) {
        GitHubInstallation installation = installationRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("GitHub installation not found"));

        List<GitHubRepoInfo> liveRepos = fetchLiveReposOrMarkError(workspaceId, installation.getInstallationId());
        Map<Long, GitHubRepoInfo> liveById = liveRepos.stream()
                .collect(Collectors.toMap(GitHubRepoInfo::githubRepoId, Function.identity(), (a, b) -> a));

        Set<Long> requestedIds = new HashSet<>(githubRepoIds);
        for (Long requestedId : requestedIds) {
            if (!liveById.containsKey(requestedId)) {
                throw new IllegalArgumentException("Repository ID " + requestedId + " is not accessible by this installation");
            }
        }

        Map<Long, GitHubRepo> existingById = repoRepository
                .findAllByWorkspaceIdOrderByFullNameAsc(workspaceId)
                .stream()
                .collect(Collectors.toMap(GitHubRepo::getGithubRepoId, Function.identity()));

        Instant now = Instant.now();
        boolean hasNewlyTracked = false;
        for (GitHubRepoInfo live : liveRepos) {
            boolean shouldTrack = requestedIds.contains(live.githubRepoId());
            GitHubRepo entity = existingById.get(live.githubRepoId());
            if (entity != null) {
                if (shouldTrack && !entity.isTracked()) {
                    hasNewlyTracked = true;
                }
                entity.setFullName(live.fullName());
                entity.setPrivate(live.isPrivate());
                entity.setDefaultBranch(live.defaultBranch());
                entity.setTracked(shouldTrack);
                entity.setUpdatedAt(now);
                repoRepository.save(entity);
            } else {
                if (shouldTrack) {
                    hasNewlyTracked = true;
                }
                GitHubRepo created = new GitHubRepo(
                        UUID.randomUUID(),
                        workspaceId,
                        installation.getId(),
                        live.githubRepoId(),
                        live.fullName(),
                        live.isPrivate(),
                        live.defaultBranch(),
                        shouldTrack,
                        now,
                        now
                );
                repoRepository.save(created);
            }
        }

        for (GitHubRepo existing : existingById.values()) {
            if (!liveById.containsKey(existing.getGithubRepoId()) && existing.isTracked()) {
                existing.setTracked(false);
                existing.setUpdatedAt(now);
                repoRepository.save(existing);
            }
        }

        if (hasNewlyTracked && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    backfillService.startBackfillIfNoneRunning(workspaceId);
                }
            });
        }

        return listTrackedRepos(workspaceId);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.isMember(#workspaceId)")
    public List<TrackedRepoResponse> listTrackedRepos(UUID workspaceId) {
        return repoRepository.findAllByWorkspaceIdAndTrackedTrueOrderByFullNameAsc(workspaceId).stream()
                .map(r -> new TrackedRepoResponse(r.getGithubRepoId(), r.getFullName()))
                .toList();
    }

    private List<GitHubRepoInfo> fetchLiveReposOrMarkError(UUID workspaceId, long installationId) {
        try {
            return gitHubClient.listInstallationRepositories(installationId);
        } catch (GitHubInstallationUnavailableException ex) {
            installationService.markInstallationError(workspaceId, GitHubInstallationUnavailableException.CODE);
            throw ex;
        }
    }
}
