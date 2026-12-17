package com.rollcall.analysis;

import com.rollcall.analysis.FlagsDtos.DismissFlagRequest;
import com.rollcall.analysis.FlagsDtos.FlagRuleType;
import com.rollcall.common.ResourceNotFoundException;
import com.rollcall.report.ReadApiQuerySupport;
import com.rollcall.report.ReadApiQuerySupport.CallerContext;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FlagDismissalService {

    private final JdbcTemplate jdbcTemplate;
    private final ReadApiQuerySupport querySupport;
    private final Clock clock;

    public FlagDismissalService(
            JdbcTemplate jdbcTemplate,
            ReadApiQuerySupport querySupport,
            Clock clock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.querySupport = querySupport;
        this.clock = clock;
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public void dismiss(UUID workspaceId, DismissFlagRequest request) {
        CallerContext caller = querySupport.resolveCaller(workspaceId);
        FlagRuleType rule = parseRule(request.rule());
        String key = request.subjectKey().trim();
        verifySubjectExistsInTrackedData(workspaceId, rule, key);

        jdbcTemplate.update("""
                INSERT INTO flag_dismissal (id, workspace_id, rule, subject_key, dismissed_by, dismissed_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (workspace_id, rule, subject_key) DO NOTHING
                """,
                UUID.randomUUID(),
                workspaceId,
                rule.name(),
                key,
                caller.memberId(),
                Timestamp.from(clock.instant())
        );
    }

    @Transactional
    @PreAuthorize("@workspaceAccess.hasRole(#workspaceId, 'PM')")
    public void undismiss(UUID workspaceId, DismissFlagRequest request) {
        querySupport.resolveCaller(workspaceId);
        FlagRuleType rule = parseRule(request.rule());
        String key = request.subjectKey().trim();
        verifySubjectExistsInTrackedData(workspaceId, rule, key);

        jdbcTemplate.update(
                "DELETE FROM flag_dismissal WHERE workspace_id = ? AND rule = ? AND subject_key = ?",
                workspaceId,
                rule.name(),
                key
        );
    }

    @Transactional(readOnly = true)
    public Set<String> loadDismissedKeys(UUID workspaceId) {
        List<String> rows = jdbcTemplate.query(
                "SELECT rule || '|' || subject_key FROM flag_dismissal WHERE workspace_id = ?",
                (rs, rowNum) -> rs.getString(1),
                workspaceId
        );
        return new HashSet<>(rows);
    }

    public static String dismissalKey(String rule, String subjectKey) {
        return rule + "|" + subjectKey;
    }

    private void verifySubjectExistsInTrackedData(UUID workspaceId, FlagRuleType rule, String subjectKey) {
        if (rule.isPrRule()) {
            UUID prId = parsePrefixedUuid(subjectKey, "pr:");
            List<UUID> found = jdbcTemplate.query("""
                    SELECT p.id
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND p.id = ? AND r.tracked = true
                    LIMIT 1
                    """,
                    (rs, rowNum) -> rs.getObject(1, UUID.class),
                    workspaceId,
                    prId
            );
            if (found.isEmpty()) {
                throw new ResourceNotFoundException("Subject not found");
            }
            return;
        }

        long githubId = parsePrefixedLong(subjectKey, "contributor:");
        if (rule == FlagRuleType.REVIEW_BOTTLENECK) {
            List<Long> found = jdbcTemplate.query("""
                    SELECT rv.reviewer_github_id
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true AND rv.reviewer_github_id = ?
                    LIMIT 1
                    """,
                    (rs, rowNum) -> rs.getLong(1),
                    workspaceId,
                    githubId
            );
            if (found.isEmpty()) {
                throw new ResourceNotFoundException("Subject not found");
            }
            return;
        }

        List<Long> found = jdbcTemplate.query("""
                SELECT 1 FROM (
                    SELECT p.author_github_id AS gid
                    FROM pull_request p
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE p.workspace_id = ? AND r.tracked = true AND p.author_github_id = ?
                    UNION ALL
                    SELECT c.author_github_id AS gid
                    FROM commit c
                    JOIN github_repo r ON r.id = c.repo_id AND r.workspace_id = c.workspace_id
                    WHERE c.workspace_id = ? AND r.tracked = true AND c.author_github_id = ?
                    UNION ALL
                    SELECT rv.reviewer_github_id AS gid
                    FROM pr_review rv
                    JOIN pull_request p ON p.id = rv.pull_request_id AND p.workspace_id = rv.workspace_id
                    JOIN github_repo r ON r.id = p.repo_id AND r.workspace_id = p.workspace_id
                    WHERE rv.workspace_id = ? AND r.tracked = true AND rv.reviewer_github_id = ?
                ) sub LIMIT 1
                """,
                (rs, rowNum) -> rs.getLong(1),
                workspaceId, githubId, workspaceId, githubId, workspaceId, githubId
        );
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("Subject not found");
        }
    }

    private static FlagRuleType parseRule(String raw) {
        try {
            return FlagRuleType.valueOf(raw.trim().toUpperCase());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid flag rule: " + raw);
        }
    }

    private static UUID parsePrefixedUuid(String key, String prefix) {
        if (!key.startsWith(prefix)) {
            throw new ResourceNotFoundException("Subject not found");
        }
        try {
            return UUID.fromString(key.substring(prefix.length()));
        } catch (IllegalArgumentException ex) {
            throw new ResourceNotFoundException("Subject not found");
        }
    }

    private static long parsePrefixedLong(String key, String prefix) {
        if (!key.startsWith(prefix)) {
            throw new ResourceNotFoundException("Subject not found");
        }
        try {
            return Long.parseLong(key.substring(prefix.length()));
        } catch (NumberFormatException ex) {
            throw new ResourceNotFoundException("Subject not found");
        }
    }
}
