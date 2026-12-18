package com.rollcall.github;

import com.rollcall.auth.CurrentUserService;
import com.rollcall.common.ConflictException;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.github.GitHubClient.GitHubInstallationDiagnostics;
import com.rollcall.github.GitHubClient.GitHubInstallationInfo;
import com.rollcall.github.GitHubDtos.DisconnectResponse;
import com.rollcall.github.GitHubDtos.InstallUrlResponse;
import com.rollcall.github.GitHubDtos.InstallationStatusResponse;
import com.rollcall.workspace.WorkspaceMemberRepository;
import com.rollcall.workspace.WorkspaceRole;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class GitHubInstallationService {

    private static final Logger log = LoggerFactory.getLogger(GitHubInstallationService.class);
    private static final Duration STATE_TTL = Duration.ofMinutes(10);

    private final GitHubInstallStateRepository stateRepository;
    private final GitHubInstallationRepository installationRepository;
    private final GitHubRepoRepository repoRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final CurrentUserService currentUserService;
    private final GitHubClient gitHubClient;
    private final GitHubProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final String appBaseUrl;

    public GitHubInstallationService(
            GitHubInstallStateRepository stateRepository,
            GitHubInstallationRepository installationRepository,
            GitHubRepoRepository repoRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            CurrentUserService currentUserService,
            GitHubClient gitHubClient,
            GitHubProperties properties,
            TransactionTemplate transactionTemplate,
            @Value("${app.base-url}") String appBaseUrl
    ) {
        this.stateRepository = stateRepository;
        this.installationRepository = installationRepository;
        this.repoRepository = repoRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.currentUserService = currentUserService;
        this.gitHubClient = gitHubClient;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.appBaseUrl = appBaseUrl.endsWith("/")
                ? appBaseUrl.substring(0, appBaseUrl.length() - 1)
                : appBaseUrl;
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public InstallUrlResponse createInstallUrl(UUID workspaceId) {
        if (installationRepository.existsByWorkspaceId(workspaceId)) {
            throw new ConflictException("Workspace already has a GitHub installation");
        }

        UUID memberId = currentUserService.getCurrentMemberId();
        Instant now = Instant.now();
        String rawNonce = GitHubStateToken.generateRawNonce();
        String stateHash = GitHubStateToken.sha256Hex(rawNonce);

        GitHubInstallState state = new GitHubInstallState(
                UUID.randomUUID(),
                workspaceId,
                memberId,
                stateHash,
                now.plus(STATE_TTL),
                now
        );
        stateRepository.save(state);

        String webBase = properties.webBaseUrl().endsWith("/")
                ? properties.webBaseUrl().substring(0, properties.webBaseUrl().length() - 1)
                : properties.webBaseUrl();
        String url = webBase + "/apps/" + properties.app().slug() + "/installations/new?state=" + rawNonce;
        return new InstallUrlResponse(url);
    }

    public String handleInstallCallback(Long installationId, String code, String rawState) {
        String connectedUrl = appBaseUrl + "/#/onboarding?github=connected";
        String errorUrl = appBaseUrl + "/#/onboarding?github=error";

        if (installationId == null || code == null || code.isBlank() || rawState == null || rawState.isBlank()) {
            return errorUrl;
        }

        UUID memberId = currentUserService.getCurrentMemberId();
        UUID workspaceId = consumeAndVerifyState(rawState, memberId);
        if (workspaceId == null) {
            return errorUrl;
        }

        try {
            // User token is held in memory only for this request to verify installation ownership.
            String userToken = gitHubClient.exchangeUserCode(code);
            List<GitHubInstallationInfo> userInstallations = gitHubClient.listUserInstallations(userToken);
            boolean ownsInstallation = userInstallations.stream()
                    .anyMatch(inst -> inst.installationId() == installationId);
            if (!ownsInstallation) {
                log.warn("Rejected GitHub installation callback: installation not owned by current user");
                return errorUrl;
            }

            GitHubInstallationInfo info = gitHubClient.getInstallation(installationId);
            Instant now = Instant.now();

            GitHubInstallation installation = new GitHubInstallation(
                    UUID.randomUUID(),
                    workspaceId,
                    info.installationId(),
                    info.accountLogin(),
                    info.accountId(),
                    info.accountType(),
                    info.repositorySelection(),
                    "ACTIVE",
                    null,
                    memberId,
                    now,
                    now
            );
            transactionTemplate.executeWithoutResult(status -> installationRepository.save(installation));
            return connectedUrl;
        } catch (DataIntegrityViolationException ex) {
            // Installation is already connected to another workspace or workspace already connected; generic error only.
            log.warn("Rejected GitHub installation callback due to uniqueness constraint");
            return errorUrl;
        } catch (Exception ex) {
            log.warn("GitHub installation callback failed: {}", ex.getClass().getSimpleName());
            return errorUrl;
        }
    }

    private UUID consumeAndVerifyState(String rawState, UUID memberId) {
        String stateHash = GitHubStateToken.sha256Hex(rawState);
        Instant now = Instant.now();

        return transactionTemplate.execute(status -> {
            GitHubInstallState state = stateRepository.findByStateHashAndMemberId(stateHash, memberId)
                    .orElse(null);
            if (state == null) {
                return null;
            }

            int updated = stateRepository.markUsedIfValid(state.getId(), state.getWorkspaceId(), memberId, now);
            if (updated == 0) {
                return null;
            }

            boolean isPm = workspaceMemberRepository.existsByWorkspaceIdAndMemberIdAndRole(
                    state.getWorkspaceId(),
                    memberId,
                    WorkspaceRole.PM
            );
            if (!isPm) {
                return null;
            }
            return state.getWorkspaceId();
        });
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public InstallationStatusResponse getInstallationStatus(UUID workspaceId) {
        GitHubInstallation installation = installationRepository.findByWorkspaceId(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("GitHub installation not found"));
        GitHubInstallationDiagnostics diag = gitHubClient
                .getInstallationDiagnostics(installation.getInstallationId())
                .orElse(null);
        if (diag == null) {
            return new InstallationStatusResponse(
                    installation.getStatus(),
                    installation.getAccountLogin(),
                    installation.getAccountType(),
                    installation.getRepositorySelection(),
                    installation.getLastError(),
                    null,
                    GitHubDiagnosticsEvaluator.REQUIRED_PERMISSIONS,
                    null,
                    null,
                    GitHubDiagnosticsEvaluator.REQUIRED_EVENTS,
                    null,
                    null,
                    false
            );
        }
        return new InstallationStatusResponse(
                installation.getStatus(),
                installation.getAccountLogin(),
                installation.getAccountType(),
                diag.repositorySelection(),
                installation.getLastError(),
                diag.permissions(),
                GitHubDiagnosticsEvaluator.REQUIRED_PERMISSIONS,
                GitHubDiagnosticsEvaluator.computeMissingPermissions(diag.permissions()),
                diag.events(),
                GitHubDiagnosticsEvaluator.REQUIRED_EVENTS,
                GitHubDiagnosticsEvaluator.computeMissingEvents(diag.events()),
                diag.suspendedAt(),
                true
        );
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public DisconnectResponse disconnectInstallation(UUID workspaceId) {
        if (!installationRepository.existsByWorkspaceId(workspaceId)) {
            throw new ResourceNotFoundException("GitHub installation not found");
        }
        // TODO (M3): decide data retention policy for historical PR/commit telemetry on disconnect.
        repoRepository.deleteAllByWorkspaceId(workspaceId);
        installationRepository.deleteByWorkspaceId(workspaceId);
        return new DisconnectResponse(
                "DISCONNECTED",
                "Workspace disconnected. You must also uninstall the RollCall GitHub App on GitHub."
        );
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markInstallationError(UUID workspaceId, String errorCode) {
        installationRepository.findByWorkspaceId(workspaceId).ifPresent(installation -> {
            installation.setStatus("ERROR");
            installation.setLastError(errorCode);
            installation.setUpdatedAt(Instant.now());
            installationRepository.save(installation);
        });
    }
}
