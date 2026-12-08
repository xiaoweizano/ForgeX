package dev.forgex.core.packages;

import java.util.regex.Pattern;

/**
 * Strict SemVer 2.0.0 value object with spec-ordered comparison (build metadata ignored).
 *
 * <p>Package versions and resolver ranges depend on this; loose versions are rejected at import.
 */
public final class SemVer implements Comparable<SemVer> {

    private static final Pattern PATTERN = Pattern.compile("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)"
            + "(?:-((?:0|[1-9][0-9]*|[0-9]*[a-zA-Z-][0-9a-zA-Z-]*)"
            + "(?:\\.(?:0|[1-9][0-9]*|[0-9]*[a-zA-Z-][0-9a-zA-Z-]*))*))?"
            + "(?:\\+([0-9a-zA-Z-]+(?:\\.[0-9a-zA-Z-]+)*))?$");

    private final int major;
    private final int minor;
    private final int patch;
    private final String prerelease;
    private final String build;
    private final String text;

    private SemVer(int major, int minor, int patch, String prerelease, String build, String text) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.prerelease = prerelease;
        this.build = build;
        this.text = text;
    }

    public static SemVer parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Version must not be blank");
        }
        var matcher = PATTERN.matcher(value.strip());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Version is not valid SemVer 2.0.0");
        }
        return new SemVer(
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)),
                matcher.group(4) == null ? "" : matcher.group(4),
                matcher.group(5) == null ? "" : matcher.group(5),
                value.strip());
    }

    public int major() {
        return major;
    }

    public int minor() {
        return minor;
    }

    public int patch() {
        return patch;
    }

    public String prerelease() {
        return prerelease;
    }

    public boolean isPrerelease() {
        return !prerelease.isEmpty();
    }

    @Override
    public int compareTo(SemVer other) {
        int byCore = Integer.compare(major, other.major) != 0
                ? Integer.compare(major, other.major)
                : Integer.compare(minor, other.minor) != 0
                        ? Integer.compare(minor, other.minor)
                        : Integer.compare(patch, other.patch);
        if (byCore != 0) {
            return byCore;
        }
        if (prerelease.isEmpty() && other.prerelease.isEmpty()) {
            return 0;
        }
        if (prerelease.isEmpty()) {
            return 1;
        }
        if (other.prerelease.isEmpty()) {
            return -1;
        }
        String[] mine = prerelease.split("\\.", -1);
        String[] theirs = other.prerelease.split("\\.", -1);
        int shared = Math.min(mine.length, theirs.length);
        for (int i = 0; i < shared; i++) {
            int compared = compareIdentifier(mine[i], theirs[i]);
            if (compared != 0) {
                return compared;
            }
        }
        return Integer.compare(mine.length, theirs.length);
    }

    private static int compareIdentifier(String left, String right) {
        boolean leftNumeric = isNumeric(left);
        boolean rightNumeric = isNumeric(right);
        if (leftNumeric && rightNumeric) {
            return Long.compare(Long.parseLong(left), Long.parseLong(right));
        }
        if (leftNumeric) {
            return -1;
        }
        if (rightNumeric) {
            return 1;
        }
        return left.compareTo(right);
    }

    private static boolean isNumeric(String value) {
        return value.matches("[0-9]+");
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SemVer semVer && compareTo(semVer) == 0;
    }

    @Override
    public int hashCode() {
        int result = major;
        result = 31 * result + minor;
        result = 31 * result + patch;
        result = 31 * result + prerelease.hashCode();
        return result;
    }

    @Override
    public String toString() {
        return text;
    }
}
