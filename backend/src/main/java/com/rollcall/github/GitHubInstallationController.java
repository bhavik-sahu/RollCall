package com.rollcall.github;

import com.rollcall.github.GitHubDtos.DisconnectResponse;
import com.rollcall.github.GitHubDtos.InstallUrlResponse;
import com.rollcall.github.GitHubDtos.InstallationStatusResponse;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// TODO (M3): handle GitHub installation webhooks (installation deleted / repositories added & removed).
@RestController
public class GitHubInstallationController {

    private final GitHubInstallationService installationService;

    public GitHubInstallationController(GitHubInstallationService installationService) {
        this.installationService = installationService;
    }

    @PostMapping("/api/workspaces/{id}/github/install-url")
    public InstallUrlResponse createInstallUrl(@PathVariable UUID id) {
        return installationService.createInstallUrl(id);
    }

    @GetMapping("/api/github/install/callback")
    public ResponseEntity<Void> handleInstallCallback(
            @RequestParam(name = "installation_id", required = false) Long installationId,
            @RequestParam(name = "setup_action", required = false) String setupAction,
            @RequestParam(name = "code", required = false) String code,
            @RequestParam(name = "state", required = false) String state
    ) {
        String redirectTarget = installationService.handleInstallCallback(installationId, code, state);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(redirectTarget))
                .build();
    }

    @GetMapping("/api/workspaces/{id}/github/installation")
    public InstallationStatusResponse getInstallationStatus(@PathVariable UUID id) {
        return installationService.getInstallationStatus(id);
    }

    @DeleteMapping("/api/workspaces/{id}/github/installation")
    public DisconnectResponse disconnectInstallation(@PathVariable UUID id) {
        return installationService.disconnectInstallation(id);
    }
}
