package com.rollcall.ingest;

import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class IngestFilters {

    private final IngestProperties properties;

    public IngestFilters(IngestProperties properties) {
        this.properties = properties;
    }

    public boolean isBotAuthor(String userType, String login) {
        if ("Bot".equalsIgnoreCase(userType)) {
            return true;
        }
        return login != null && login.toLowerCase().endsWith("[bot]");
    }

    public boolean isMergeCommit(int parentCount) {
        return parentCount > 1;
    }

    public boolean isOnlyIgnoredFiles(Collection<String> filePaths) {
        if (filePaths == null || filePaths.isEmpty()) {
            return false;
        }
        List<String> patterns = properties.ignoredLockfiles();
        for (String path : filePaths) {
            if (!matchesAnyPattern(path, patterns)) {
                return false;
            }
        }
        return true;
    }

    public String truncate(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    public String firstLineTruncated(String message, int maxLength) {
        if (message == null) {
            return "";
        }
        int newlineIdx = message.indexOf('\n');
        int crIdx = message.indexOf('\r');
        int end = message.length();
        if (newlineIdx >= 0) {
            end = Math.min(end, newlineIdx);
        }
        if (crIdx >= 0) {
            end = Math.min(end, crIdx);
        }
        String firstLine = message.substring(0, end).trim();
        return truncate(firstLine, maxLength);
    }

    private static boolean matchesAnyPattern(String rawPath, List<String> patterns) {
        if (rawPath == null || rawPath.isBlank()) {
            return false;
        }
        String path = rawPath.replace('\\', '/');
        if (path.startsWith("./")) {
            path = path.substring(2);
        }
        int lastSlash = path.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? path.substring(lastSlash + 1) : path;

        for (String pattern : patterns) {
            if (pattern == null || pattern.isBlank()) {
                continue;
            }
            if (pattern.endsWith("/")) {
                if (path.startsWith(pattern) || path.contains("/" + pattern)) {
                    return true;
                }
            } else if (pattern.startsWith("*.")) {
                String suffix = pattern.substring(1);
                if (fileName.endsWith(suffix)) {
                    return true;
                }
            } else {
                if (fileName.equals(pattern) || path.equals(pattern)) {
                    return true;
                }
            }
        }
        return false;
    }
}
