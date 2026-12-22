package com.rollcall.report;

import com.rollcall.report.ReadApiDtos.ActivityItem;
import com.rollcall.report.ReadApiDtos.CursorPage;
import com.rollcall.report.ReadApiDtos.DeveloperProfileResponse;
import com.rollcall.report.ReadApiDtos.PullRequestDetail;
import com.rollcall.report.ReadApiDtos.PullRequestItem;
import com.rollcall.report.ReadApiDtos.RepoSummaryItem;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/workspaces/{id}")
public class ReadApiController {

    private final PullRequestReadService pullRequestReadService;
    private final TeamReadService teamReadService;
    private final ActivityAndProfileService activityAndProfileService;

    public ReadApiController(
            PullRequestReadService pullRequestReadService,
            TeamReadService teamReadService,
            ActivityAndProfileService activityAndProfileService
    ) {
        this.pullRequestReadService = pullRequestReadService;
        this.teamReadService = teamReadService;
        this.activityAndProfileService = activityAndProfileService;
    }

    @GetMapping("/pull-requests")
    public CursorPage<PullRequestItem> listPullRequests(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String author,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) @Min(1) Integer limit
    ) {
        return pullRequestReadService.listPullRequests(id, repoId, state, author, q, from, to, cursor, limit);
    }

    @GetMapping("/pull-requests/{prId}")
    public PullRequestDetail getPullRequestDetail(
            @PathVariable UUID id,
            @PathVariable UUID prId
    ) {
        return pullRequestReadService.getPullRequestDetail(id, prId);
    }

    @GetMapping("/team")
    public List<?> getTeam(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return teamReadService.getTeam(id, repoId, from, to);
    }

    @GetMapping("/developers/{githubId}/profile")
    public DeveloperProfileResponse getDeveloperProfile(
            @PathVariable UUID id,
            @PathVariable long githubId,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) @Min(1) Integer limit
    ) {
        return activityAndProfileService.getDeveloperProfile(id, githubId, repoId, from, to, cursor, limit);
    }

    @GetMapping("/activity")
    public CursorPage<ActivityItem> getActivity(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) String author,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) @Min(1) Integer limit
    ) {
        return activityAndProfileService.getActivity(id, repoId, author, type, from, to, cursor, limit);
    }

    @GetMapping("/repos/summary")
    public List<RepoSummaryItem> getRepoSummaries(
            @PathVariable UUID id,
            @RequestParam(name = "repo", required = false) UUID repoId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return teamReadService.getRepoSummaries(id, repoId, from, to);
    }
}
