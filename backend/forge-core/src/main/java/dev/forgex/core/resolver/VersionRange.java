package dev.forgex.core.resolver;

import dev.forgex.core.packages.SemVer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Version range expressions per {@code specs/COMPATIBILITY_BASELINE.md} §5:
 *
 * <ul>
 *   <li>exact: {@code 3.5.16}
 *   <li>wildcard: {@code 3.5.x}, {@code *}
 *   <li>caret: {@code ^1.2.3} (>=1.2.3 {@literal <}2.0.0)
 *   <li>tilde: {@code ~1.2.3} (>=1.2.3 {@literal <}1.3.0)
 *   <li>comparator set: {@code >=3.5.0 <3.6.0} — all comparators must hold
 * </ul>
 *
 * <p>Prerelease versions satisfy ranges only when a comparator explicitly mentions a prerelease of
 * the same major.minor.patch triple.
 */
public final class VersionRange {

    private final String expression;
    private final List<Comparator> comparators;

    private VersionRange(String expression, List<Comparator> comparators) {
        this.expression = expression;
        this.comparators = List.copyOf(comparators);
    }

    public static VersionRange parse(String expression) {
        Objects.requireNonNull(expression, "expression");
        String trimmed = expression.strip();
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            throw new IllegalArgumentException("Invalid version range: " + expression);
        }
        if ("*".equals(trimmed)) {
            return new VersionRange(trimmed, List.of());
        }

        String work = trimmed;
        List<Comparator> comparators = new ArrayList<>();
        if (work.startsWith("^")) {
            SemVer base = SemVer.parse(work.substring(1));
            comparators.add(Comparator.atLeast(base));
            comparators.add(Comparator.below(bumpMajor(base)));
            return new VersionRange(trimmed, comparators);
        }
        if (work.startsWith("~")) {
            SemVer base = SemVer.parse(work.substring(1));
            comparators.add(Comparator.atLeast(base));
            comparators.add(Comparator.below(bumpMinor(base)));
            return new VersionRange(trimmed, comparators);
        }

        if (isComparatorSet(work)) {
            for (String part : work.split("\\s+")) {
                comparators.add(Comparator.parse(part));
            }
            return new VersionRange(trimmed, comparators);
        }

        // Exact or wildcard.
        if (work.indexOf('x') >= 0 || work.indexOf('X') >= 0 || work.indexOf('*') >= 0) {
            comparators.addAll(wildcardComparators(work));
            if (comparators.isEmpty()) {
                throw new IllegalArgumentException("Invalid version range: " + expression);
            }
            return new VersionRange(trimmed, comparators);
        }
        comparators.add(Comparator.exact(SemVer.parse(work)));
        return new VersionRange(trimmed, comparators);
    }

    public boolean matches(SemVer version) {
        for (Comparator comparator : comparators) {
            if (!comparator.matches(version)) {
                return false;
            }
        }
        if (version.isPrerelease() && !allowsPrerelease(version, comparators)) {
            return false;
        }
        return true;
    }

    public boolean matches(String versionText) {
        return matches(SemVer.parse(versionText));
    }

    public String expression() {
        return expression;
    }

    private static boolean allowsPrerelease(SemVer version, List<Comparator> comparators) {
        for (Comparator comparator : comparators) {
            if (comparator.reference() != null
                    && comparator.reference().isPrerelease()
                    && comparator.reference().major() == version.major()
                    && comparator.reference().minor() == version.minor()
                    && comparator.reference().patch() == version.patch()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isComparatorSet(String value) {
        return value.contains(">") || value.contains("<") || value.contains("=");
    }

    private static List<Comparator> wildcardComparators(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        String[] parts = lower.split("\\.");
        // Strip prerelease/build suffixes on the wildcard segment, e.g. 1.2.x-rc.1 -> unsupported.
        if (parts[parts.length - 1].contains("-") || parts[parts.length - 1].contains("+")) {
            throw new IllegalArgumentException("Prerelease wildcards are not supported: " + value);
        }
        for (String part : parts) {
            if (!part.equals("*") && !part.equals("x") && !part.matches("[0-9]+")) {
                throw new IllegalArgumentException("Invalid wildcard segment in: " + value);
            }
        }
        int wildcards = 0;
        for (String part : parts) {
            if (part.equals("*") || part.equals("x")) {
                wildcards++;
            } else if (wildcards > 0) {
                throw new IllegalArgumentException("Wildcard must be the last segment: " + value);
            }
        }
        if (wildcards == 0) {
            throw new IllegalArgumentException("No wildcard found in: " + value);
        }
        int significant = parts.length - wildcards;
        if (significant == 0) {
            return List.of(); // "*" matches everything.
        }
        List<Comparator> comparators = new ArrayList<>();
        long[] lowerBound = new long[] {0, 0, 0};
        for (int i = 0; i < significant; i++) {
            lowerBound[i] = Long.parseLong(parts[i]);
        }
        comparators.add(Comparator.atLeastSemVer(lowerBound[0], lowerBound[1], lowerBound[2], ""));
        long upperMajor = lowerBound[0];
        long upperMinor = lowerBound[1];
        long upperPatch = lowerBound[2];
        if (significant == 1) {
            upperMajor += 1;
            upperMinor = 0;
            upperPatch = 0;
        } else if (significant == 2) {
            upperMinor += 1;
            upperPatch = 0;
        } else {
            upperPatch += 1;
        }
        comparators.add(Comparator.belowSemVer(upperMajor, upperMinor, upperPatch));
        return comparators;
    }

    private static SemVer bumpMajor(SemVer base) {
        return SemVer.parse((base.major() + 1) + ".0.0");
    }

    private static SemVer bumpMinor(SemVer base) {
        return SemVer.parse(base.major() + "." + (base.minor() + 1) + ".0");
    }

    private record Comparator(Kind kind, SemVer reference) {

        enum Kind {
            EXACT,
            AT_LEAST,
            AT_MOST,
            ABOVE,
            BELOW
        }

        static Comparator exact(SemVer reference) {
            return new Comparator(Kind.EXACT, reference);
        }

        static Comparator atLeast(SemVer reference) {
            return new Comparator(Kind.AT_LEAST, reference);
        }

        static Comparator atMost(SemVer reference) {
            return new Comparator(Kind.AT_MOST, reference);
        }

        static Comparator above(SemVer reference) {
            return new Comparator(Kind.ABOVE, reference);
        }

        static Comparator below(SemVer reference) {
            return new Comparator(Kind.BELOW, reference);
        }

        static Comparator atLeastSemVer(long major, long minor, long patch, String prerelease) {
            return atLeast(SemVer.parse(major + "." + minor + "." + patch + prefix(prerelease)));
        }

        static Comparator belowSemVer(long major, long minor, long patch) {
            return below(SemVer.parse(major + "." + minor + "." + patch));
        }

        static Comparator parse(String token) {
            String work = token.strip();
            if (work.startsWith(">=")) {
                return atLeast(SemVer.parse(work.substring(2)));
            }
            if (work.startsWith("<=")) {
                return atMost(SemVer.parse(work.substring(2)));
            }
            if (work.startsWith(">")) {
                return above(SemVer.parse(work.substring(1)));
            }
            if (work.startsWith("<")) {
                return below(SemVer.parse(work.substring(1)));
            }
            if (work.startsWith("=")) {
                return exact(SemVer.parse(work.substring(1)));
            }
            return exact(SemVer.parse(work));
        }

        boolean matches(SemVer version) {
            int order = version.compareTo(reference);
            return switch (kind) {
                case EXACT -> order == 0;
                case AT_LEAST -> order >= 0;
                case AT_MOST -> order <= 0;
                case ABOVE -> order > 0;
                case BELOW -> order < 0;
            };
        }

        private static String prefix(String prerelease) {
            return prerelease == null || prerelease.isEmpty() ? "" : "-" + prerelease;
        }
    }
}
