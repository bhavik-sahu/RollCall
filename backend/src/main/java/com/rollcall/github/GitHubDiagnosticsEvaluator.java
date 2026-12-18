package com.rollcall.github;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Evaluates GitHub App installation permissions and subscribed webhook events
 * against RollCall's required configuration.
 */
public final class GitHubDiagnosticsEvaluator {

    public static final Map<String, String> REQUIRED_PERMISSIONS;
    public static final List<String> REQUIRED_EVENTS = List.of(
            "pull_request",
            "pull_request_review",
            "push",
            "check_run",
            "issues"
    );

    static {
        Map<String, String> perms = new LinkedHashMap<>();
        perms.put("metadata", "read");
        perms.put("pull_requests", "read");
        perms.put("contents", "read");
        perms.put("issues", "read");
        perms.put("checks", "read");
        perms.put("statuses", "read");
        REQUIRED_PERMISSIONS = Collections.unmodifiableMap(perms);
    }

    private GitHubDiagnosticsEvaluator() {
    }

    public static List<String> computeMissingPermissions(Map<String, String> grantedPermissions) {
        Map<String, String> granted = grantedPermissions != null ? grantedPermissions : Map.of();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> entry : REQUIRED_PERMISSIONS.entrySet()) {
            String perm = entry.getKey();
            String requiredLevel = entry.getValue();
            String actualLevel = granted.get(perm);
            if (permissionRank(actualLevel) < permissionRank(requiredLevel)) {
                missing.add(perm);
            }
        }
        return missing;
    }

    public static List<String> computeMissingEvents(List<String> subscribedEvents) {
        List<String> subscribed = subscribedEvents != null ? subscribedEvents : List.of();
        List<String> missing = new ArrayList<>();
        for (String event : REQUIRED_EVENTS) {
            if (!subscribed.contains(event)) {
                missing.add(event);
            }
        }
        return missing;
    }

    private static int permissionRank(String level) {
        if (level == null) {
            return 0;
        }
        return switch (level.trim().toLowerCase(Locale.ROOT)) {
            case "read" -> 1;
            case "write" -> 2;
            case "admin" -> 3;
            default -> 0;
        };
    }
}
