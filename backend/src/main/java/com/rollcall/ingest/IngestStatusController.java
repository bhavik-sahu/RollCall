package com.rollcall.ingest;

import com.rollcall.ingest.IngestStatusService.IngestStatusResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class IngestStatusController {

    private final IngestStatusService statusService;

    public IngestStatusController(IngestStatusService statusService) {
        this.statusService = statusService;
    }

    @GetMapping("/api/workspaces/{id}/ingest/status")
    public IngestStatusResponse getIngestStatus(@PathVariable UUID id) {
        return statusService.getStatus(id);
    }
}
