package com.rollcall.github;

import com.rollcall.github.GitHubDtos.AvailableRepoResponse;
import com.rollcall.github.GitHubDtos.TrackedRepoResponse;
import com.rollcall.github.GitHubDtos.UpdateTrackedReposRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GitHubRepoController {

    private final GitHubRepoService repoService;

    public GitHubRepoController(GitHubRepoService repoService) {
        this.repoService = repoService;
    }

    @GetMapping("/api/workspaces/{id}/github/repos/available")
    public List<AvailableRepoResponse> listAvailableRepos(@PathVariable UUID id) {
        return repoService.listAvailableRepos(id);
    }

    @PutMapping("/api/workspaces/{id}/github/repos/tracked")
    public List<TrackedRepoResponse> updateTrackedRepos(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTrackedReposRequest request
    ) {
        return repoService.updateTrackedRepos(id, request.githubRepoIds());
    }

    @GetMapping("/api/workspaces/{id}/repos")
    public List<TrackedRepoResponse> listTrackedRepos(@PathVariable UUID id) {
        return repoService.listTrackedRepos(id);
    }
}
