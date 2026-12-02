package com.rollcall.workspace;

import com.rollcall.workspace.WorkspaceDtos.CreateWorkspaceRequest;
import com.rollcall.workspace.WorkspaceDtos.UpdateMemberRoleRequest;
import com.rollcall.workspace.WorkspaceDtos.WorkspaceMemberResponse;
import com.rollcall.workspace.WorkspaceDtos.WorkspaceResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    public WorkspaceController(WorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse createWorkspace(@Valid @RequestBody CreateWorkspaceRequest request) {
        return workspaceService.createWorkspace(request.name());
    }

    @GetMapping("/{id}")
    public WorkspaceResponse getWorkspace(@PathVariable UUID id) {
        return workspaceService.getWorkspace(id);
    }

    @GetMapping("/{id}/members")
    public List<WorkspaceMemberResponse> listMembers(@PathVariable UUID id) {
        return workspaceService.listMembers(id);
    }

    @PatchMapping("/{id}/members/{memberId}")
    public WorkspaceMemberResponse updateMemberRole(
            @PathVariable UUID id,
            @PathVariable UUID memberId,
            @Valid @RequestBody UpdateMemberRoleRequest request
    ) {
        return workspaceService.updateMemberRole(id, memberId, request);
    }

    @DeleteMapping("/{id}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable UUID id, @PathVariable UUID memberId) {
        workspaceService.removeMember(id, memberId);
    }
}
