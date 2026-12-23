package com.harding.hestia.service.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/** The arguments of one tool call. A bad argument is an IllegalArgumentException, which the agent reads as a tool error. */
public final class ToolArguments {

    private final Map<String, Object> values;
    private final ObjectMapper objectMapper;

    ToolArguments(Map<String, Object> values, ObjectMapper objectMapper) {
        this.values = values == null ? Map.of() : values;
        this.objectMapper = objectMapper;
    }

    public LocalDate date(String name, LocalDate defaultDate) {
        String value = string(name);
        if (value == null) {
            return defaultDate;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("%s must be an ISO date like 2026-12-16, not '%s'.".formatted(name, value));
        }
    }

    public int integer(String name, int defaultValue) {
        Object value = values.get(name);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Number number && number.doubleValue() == number.intValue()) {
            return number.intValue();
        }
        throw new IllegalArgumentException("%s must be a whole number, not '%s'.".formatted(name, value));
    }

    public UUID uuid(String name) {
        String value = string(name);
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("%s must be an id from a list tool, not '%s'.".formatted(name, value));
        }
    }

    public String string(String name) {
        Object value = values.get(name);
        return value == null || value.toString().isBlank() ? null : value.toString();
    }

    /** The names in a list argument, each one of allowed. Empty when the argument is left out. */
    public Set<String> names(String name, Set<String> allowed) {
        Object value = values.get(name);
        if (value == null) {
            return Set.of();
        }
        if (value instanceof List<?> list && list.stream().allMatch(item -> item instanceof String text && allowed.contains(text))) {
            return list.stream().map(String.class::cast).collect(Collectors.toUnmodifiableSet());
        }
        throw new IllegalArgumentException("%s must be a list of: %s.".formatted(name, String.join(", ", new TreeSet<>(allowed))));
    }

    /** The arguments as one object, without the named arguments. */
    public <T> T as(Class<T> type, String... except) {
        Map<String, Object> fields = new HashMap<>(values);
        for (String name : except) {
            fields.remove(name);
        }
        // Jackson names the bad field in an IllegalArgumentException.
        return objectMapper.convertValue(fields, type);
    }
}
