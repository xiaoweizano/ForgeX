package dev.forgex.common.trace;

import dev.forgex.common.id.IdGenerator;
import java.util.regex.Pattern;

/**
 * Request correlation identifiers.
 *
 * <p>Incoming identifiers are accepted only when they are short, printable and log-safe. Anything
 * else is replaced with a freshly generated ULID.
 */
public final class TraceIds {

    public static final String HEADER_NAME = "X-Trace-Id";
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;

    private static final Pattern SAFE_PATTERN =
            Pattern.compile("^[A-Za-z0-9._-]{" + MIN_LENGTH + "," + MAX_LENGTH + "}$");

    private TraceIds() {}

    public static boolean isValid(String candidate) {
        return candidate != null && SAFE_PATTERN.matcher(candidate).matches();
    }

    public static String resolve(String candidate, IdGenerator idGenerator) {
        if (isValid(candidate)) {
            return candidate;
        }
        return idGenerator.generate();
    }
}
