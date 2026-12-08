package dev.forgex.core.build;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Redacts secrets and machine-specific noise from build logs before persistence (SECURITY.md).
 * Conservative by design: better to remove a benign path than to leak a credential.
 */
public final class BuildLogSanitizer {

    private static final int MAX_LINES = 4_000;

    private static final List<Pattern> REDACTIONS = List.of(
            // Credentials in URLs: scheme://user:pass@host
            Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]*://)[^/@\\s]+:[^/@\\s]+@"),
            // Authorization / bearer tokens
            Pattern.compile("(?i)(authorization\\s*[:=]\\s*)(bearer\\s+)?[^\\s,;]+"),
            Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]{8,}"),
            // Password-like key/value pairs (properties, CLI args, YAML)
            Pattern.compile(
                    "(?i)((?:password|passwd|pwd|secret|token|api[_-]?key|access[_-]?key)(?:\\s*[:=]\\s*))[^\\s,;\"']+"),
            // Common tokens
            Pattern.compile("\\bghp_[A-Za-z0-9]{20,}\\b"),
            Pattern.compile("\\bsk-[A-Za-z0-9]{20,}\\b"),
            Pattern.compile("\\bnpm_[A-Za-z0-9]{20,}\\b"),
            // Absolute workspace paths under the platform storage root are noisy and machine-specific
            Pattern.compile("(?i)(?:[A-Z]:\\\\|/)[^\\s]*?(?:generations|workspaces)[^\\s]*?"));

    private BuildLogSanitizer() {}

    public static String sanitize(String log) {
        if (log == null || log.isEmpty()) {
            return "";
        }
        String sanitized = log.replace("\r\n", "\n").replace('\r', '\n');
        for (Pattern pattern : REDACTIONS) {
            sanitized = pattern.matcher(sanitized).replaceAll(match -> {
                String matched = match.group();
                if (matched.contains("://")) {
                    return match.group(1) + "[redacted]@";
                }
                if (matched.regionMatches(true, 0, "authorization", 0, 13)) {
                    return match.group(1) + "[redacted]";
                }
                if (matched.regionMatches(true, 0, "bearer", 0, 6)) {
                    return "[redacted]";
                }
                if (matched.startsWith("ghp_") || matched.startsWith("sk-") || matched.startsWith("npm_")) {
                    return "[redacted-token]";
                }
                if (match.groupCount() >= 1) {
                    return match.group(1) + "[redacted]";
                }
                return "[redacted-path]";
            });
        }
        String[] lines = sanitized.split("\n", -1);
        if (lines.length <= MAX_LINES) {
            return sanitized;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("[log truncated: showing first ")
                .append(MAX_LINES / 2)
                .append(" and last ")
                .append(MAX_LINES - MAX_LINES / 2)
                .append(" lines]\n");
        for (int i = 0; i < MAX_LINES / 2; i++) {
            builder.append(lines[i]).append('\n');
        }
        for (int i = lines.length - (MAX_LINES - MAX_LINES / 2); i < lines.length; i++) {
            builder.append(lines[i]).append('\n');
        }
        return builder.toString();
    }
}
