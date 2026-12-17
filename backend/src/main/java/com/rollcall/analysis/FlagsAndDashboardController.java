package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.DashboardSummaryResponse;
import com.rollcall.analysis.FlagsDtos.DismissFlagRequest;
import com.rollcall.analysis.FlagsDtos.FlagItem;
import com.rollcall.analysis.FlagsDtos.StandupDigestResponse;
import com.rollcall.analysis.FlagsDtos.UpdateSettingsRequest;
import com.rollcall.analysis.FlagsDtos.WorkspaceSettingsResponse;
import com.rollcall.report.ReadApiDtos.CursorPage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/workspaces/{id}")
public class FlagsAndDashboardController {

    private final FlagsService flagsService;
    private final FlagDismissalService dismissalService;
    private final WorkspaceSettingsService settingsService;
    private final DashboardSummaryService summaryService;
    private final StandupDigestService standupService;

    public FlagsAndDashboardController(
            FlagsService flagsService,
            FlagDismissalService dismissalService,
            WorkspaceSettingsService settingsService,
            DashboardSummaryService summaryService,
            StandupDigestService standupService
    ) {
        this.flagsService = flagsService;
        this.dismissalService = dismissalService;
        this.settingsService = settingsService;
        this.summaryService = summaryService;
        this.standupService = standupService;
    }

    @GetMapping("/flags")
    public CursorPage<FlagItem> listFlags(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) String rule,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) Boolean includeDismissed,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) @Min(1) Integer limit
    ) {
        return flagsService.listFlags(id, repoId, rule, severity, includeDismissed, cursor, limit);
    }

    @PostMapping("/flags/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismissFlag(
            @PathVariable UUID id,
            @Valid @RequestBody DismissFlagRequest request
    ) {
        dismissalService.dismiss(id, request);
    }

    @DeleteMapping("/flags/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undismissFlag(
            @PathVariable UUID id,
            @Valid @RequestBody DismissFlagRequest request
    ) {
        dismissalService.undismiss(id, request);
    }

    @GetMapping("/settings")
    public WorkspaceSettingsResponse getSettings(@PathVariable UUID id) {
        return settingsService.getSettings(id);
    }

    @PatchMapping("/settings")
    public WorkspaceSettingsResponse updateSettings(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSettingsRequest request
    ) {
        return settingsService.updateSettings(id, request);
    }

    @GetMapping("/summary")
    public DashboardSummaryResponse getSummary(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return summaryService.getSummary(id, repoId, from, to);
    }

    @GetMapping("/standup")
    public StandupDigestResponse getStandup(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return standupService.getStandup(id, repoId, from, to);
    }
}
