package dev.forgex.common.id;

import java.util.regex.Pattern;

/** ULID syntax helpers. */
public final class Ulids {

    private static final Pattern ULID_PATTERN = Pattern.compile("^[0-9A-HJKMNP-TV-Z]{26}$");

    private Ulids() {}

    public static boolean isValid(String value) {
        return value != null && ULID_PATTERN.matcher(value).matches();
    }

    public static String requireValid(String value, String fieldName) {
        if (!isValid(value)) {
            throw new IllegalArgumentException(fieldName + " must be a 26-character ULID");
        }
        return value;
    }
}
