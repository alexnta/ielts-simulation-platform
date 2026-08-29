package com.ielts.catalog.infrastructure;

import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** Reading helpers for a source file, which is authored by hand and often incomplete. */
final class CatalogSourceJson {

    private CatalogSourceJson() {
    }

    static String requiredString(JsonNode element, String propertyName) {
        String value = optionalString(element, propertyName);
        if (value == null) {
            throw new IllegalStateException("Source property '" + propertyName + "' is required.");
        }
        return value;
    }

    static String optionalString(JsonNode element, String propertyName) {
        JsonNode value = element == null ? null : element.get(propertyName);
        return value != null && value.isString() ? value.stringValue() : null;
    }

    static Integer optionalInt(JsonNode element, String propertyName) {
        JsonNode value = element == null ? null : element.get(propertyName);
        return value != null && value.isIntegralNumber() ? value.asInt() : null;
    }

    static Boolean optionalBool(JsonNode element, String propertyName) {
        JsonNode value = element == null ? null : element.get(propertyName);
        return value != null && value.isBoolean() ? value.booleanValue() : null;
    }

    static int requiredInt(JsonNode element, String propertyName) {
        Integer value = optionalInt(element, propertyName);
        if (value == null) {
            throw new IllegalStateException("Source property '" + propertyName + "' is required.");
        }
        return value;
    }

    static List<JsonNode> array(JsonNode element, String propertyName) {
        JsonNode value = element == null ? null : element.get(propertyName);
        List<JsonNode> items = new ArrayList<>();
        if (value != null && value.isArray()) {
            value.forEach(items::add);
        }
        return items;
    }

    static List<JsonNode> requiredArray(JsonNode element, String propertyName) {
        JsonNode value = element == null ? null : element.get(propertyName);
        if (value == null || !value.isArray()) {
            throw new IllegalStateException("Source property '" + propertyName + "' is required.");
        }
        List<JsonNode> items = new ArrayList<>();
        value.forEach(items::add);
        return items;
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
