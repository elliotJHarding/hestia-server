package com.harding.hestia.service.area;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The checks on what members and the agent write to an area. Each check names the field in its message,
 * because the agent reads the message and corrects its call.
 */
final class Fields {

    static final int TEXT_LENGTH = 200;
    static final int LONG_TEXT_LENGTH = 2_000;

    private static final Pattern PHONE = Pattern.compile("\\+?[0-9][0-9 ()-]{5,30}");

    private Fields() {
    }

    static String required(String field, String value) {
        String text = optional(field, value);
        if (text == null) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return text;
    }

    static String optional(String field, String value) {
        return optional(field, value, TEXT_LENGTH);
    }

    static String optional(String field, String value, int max) {
        return withMaxLength(field, value, max);
    }

    static String requiredLong(String field, String value) {
        String text = optionalLong(field, value);
        if (text == null) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return text;
    }

    static String optionalLong(String field, String value) {
        return withMaxLength(field, value, LONG_TEXT_LENGTH);
    }

    static Integer notNegative(String field, Integer value) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException(field + " cannot be negative.");
        }
        return value;
    }

    static BigDecimal notNegative(String field, BigDecimal value) {
        if (value != null && value.signum() < 0) {
            throw new IllegalArgumentException(field + " cannot be negative.");
        }
        return value;
    }

    static Integer between(String field, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw new IllegalArgumentException("%s must be from %d to %d, not %d.".formatted(field, min, max, value));
        }
        return value;
    }

    /** Digits, spaces, +, - and brackets only. Why: the app makes a call from it. */
    static String phone(String field, String phone) {
        String value = optional(field, phone);
        if (value != null && !PHONE.matcher(value).matches()) {
            throw new IllegalArgumentException(field + " must be a phone number: digits, spaces, +, - and brackets.");
        }
        return value;
    }

    static <T> T required(String field, T value) {
        if (value == null) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return value;
    }

    /** The value, or kept when the value is left out. */
    static <T> T orKept(T value, T kept) {
        return value != null ? value : kept;
    }

    /** As {@link #orKept(Object, Object)}, but a field that clear names becomes empty when the value is left out. */
    static <T> T orKept(String field, T value, T kept, Set<String> clear) {
        return clear.contains(field) ? value : orKept(value, kept);
    }

    /**
     * True when two references, such as a number plate or a policy number, are the same.
     * Case and spaces do not count: "ab12 cde" is "AB12CDE".
     */
    static boolean sameReference(String a, String b) {
        return a != null && b != null && normalisedReference(a).equals(normalisedReference(b));
    }

    private static String normalisedReference(String reference) {
        return reference.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }

    static <T> List<T> atMost(String field, List<T> values, int max) {
        if (values == null) {
            return List.of();
        }
        if (values.size() > max) {
            throw new IllegalArgumentException("%s has %d entries. The limit is %d.".formatted(field, values.size(), max));
        }
        if (values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException(field + " has an empty entry.");
        }
        return values;
    }

    private static String withMaxLength(String field, String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > max) {
            throw new IllegalArgumentException("%s has %d characters. The limit is %d.".formatted(field, text.length(), max));
        }
        return text;
    }
}
