package com.rollcall.ingest;

import com.rollcall.ingest.BackfillService.BackfillJobResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BackfillController {

    private final BackfillService backfillService;

    public BackfillController(BackfillService backfillService) {
        this.backfillService = backfillService;
    }

    @PostMapping("/api/workspaces/{id}/github/backfill")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BackfillJobResponse startBackfill(@PathVariable UUID id) {
        return backfillService.startBackfill(id);
    }

    @GetMapping("/api/workspaces/{id}/github/backfill")
    public BackfillJobResponse getLatestBackfill(@PathVariable UUID id) {
        return backfillService.getLatestBackfill(id);
    }
}
