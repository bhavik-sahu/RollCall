package com.rollcall.workspace;

import com.rollcall.workspace.WorkspaceDtos.AcceptInviteRequest;
import com.rollcall.workspace.WorkspaceDtos.AcceptInviteResponse;
import com.rollcall.workspace.WorkspaceDtos.CreateInviteRequest;
import com.rollcall.workspace.WorkspaceDtos.InviteCreatedResponse;
import com.rollcall.workspace.WorkspaceDtos.InviteSummaryResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InviteController {

    private final InviteService inviteService;

    public InviteController(InviteService inviteService) {
        this.inviteService = inviteService;
    }

    @PostMapping("/api/workspaces/{id}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteCreatedResponse createInvite(
            @PathVariable UUID id,
            @Valid @RequestBody CreateInviteRequest request
    ) {
        return inviteService.createInvite(id, request);
    }

    @GetMapping("/api/workspaces/{id}/invites")
    public List<InviteSummaryResponse> listPendingInvites(@PathVariable UUID id) {
        return inviteService.listPendingInvites(id);
    }

    @DeleteMapping("/api/workspaces/{id}/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeInvite(@PathVariable UUID id, @PathVariable UUID inviteId) {
        inviteService.revokeInvite(id, inviteId);
    }

    // TODO (M2+): add rate limiting on /api/invites/accept
    @PostMapping("/api/invites/accept")
    public AcceptInviteResponse acceptInvite(@Valid @RequestBody AcceptInviteRequest request) {
        return inviteService.acceptInvite(request.token());
    }
}
