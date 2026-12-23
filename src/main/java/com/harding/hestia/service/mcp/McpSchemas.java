package com.harding.hestia.service.mcp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Small builders for the JSON Schema of tool inputs. */
final class McpSchemas {

    private McpSchemas() {
    }

    /** An optional property also accepts null, because agents often send null for "no value". */
    static Map<String, Object> object(Map<String, Object> properties, List<String> required) {
        Map<String, Object> withNullableOptionals = new LinkedHashMap<>();
        properties.forEach((name, property) -> withNullableOptionals.put(name,
                required.contains(name) ? property : nullable(property)));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", withNullableOptionals);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        schema.put("additionalProperties", false);
        return schema;
    }

    @SuppressWarnings("unchecked")
    private static Object nullable(Object property) {
        if (!(property instanceof Map<?, ?> map) || !(map.get("type") instanceof String type)) {
            return property;
        }
        Map<String, Object> schema = new LinkedHashMap<>((Map<String, Object>) map);
        schema.put("type", List.of(type, "null"));
        if (schema.get("enum") instanceof List<?> values) {
            List<Object> withNull = new ArrayList<>(values);
            withNull.add(null);
            schema.put("enum", withNull);
        }
        return schema;
    }

    static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    static Map<String, Object> date(String description) {
        return Map.of("type", "string", "format", "date", "description", description);
    }

    static Map<String, Object> id(String description) {
        return Map.of("type", "string", "format", "uuid", "description", description);
    }

    static Map<String, Object> integer(String description) {
        return Map.of("type", "integer", "minimum", 0, "description", description);
    }

    static Map<String, Object> number(String description) {
        return Map.of("type", "number", "minimum", 0, "description", description);
    }

    static Map<String, Object> bool(String description) {
        return Map.of("type", "boolean", "description", description);
    }

    static Map<String, Object> oneOf(String description, Enum<?>... values) {
        return oneOf(description, Arrays.stream(values).map(Enum::name).toArray(String[]::new));
    }

    static Map<String, Object> oneOf(String description, String... values) {
        return Map.of("type", "string", "enum", List.of(values), "description", description);
    }

    static Map<String, Object> array(String description, Map<String, Object> items) {
        return Map.of("type", "array", "items", items, "description", description);
    }

    /** The dates that a save empties. The server's rules on a member's dates still apply. */
    static Map<String, Object> clear(Set<String> dates) {
        return array("The dates to empty, by field name. Use it when a date is wrong and you do not know the right "
                + "one. A date that you only leave out, or send as null, keeps its value.",
                oneOf("A date field.", dates.stream().sorted().toArray(String[]::new)));
    }

    /** An array of objects that have the given properties. */
    static Map<String, Object> arrayOf(String description, Map<String, Object> itemProperties, String... required) {
        return array(description, object(itemProperties, List.of(required)));
    }
}
