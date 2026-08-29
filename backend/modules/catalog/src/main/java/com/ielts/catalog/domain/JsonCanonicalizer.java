package com.ielts.catalog.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.json.JsonFactory;

/**
 * Rewrites JSON into the exact bytes .NET's {@code Utf8JsonWriter} produces for
 * the same document, so a content hash computed here equals the one the .NET
 * host computed. Object keys are ordered by UTF-16 code unit, numbers are copied
 * verbatim (2.50 stays 2.50), and strings are escaped by .NET's default rules,
 * which are stricter than any JSON library's: it also escapes the characters
 * that would be dangerous if the JSON were dropped into HTML or a script.
 */
public final class JsonCanonicalizer {

    private static final JsonFactory FACTORY = new JsonFactory();
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private JsonCanonicalizer() {
    }

    public static String canonicalize(String json) {
        try (JsonParser parser = FACTORY.createParser(json)) {
            parser.nextToken();
            Object value = read(parser);
            StringBuilder out = new StringBuilder(json.length() + 16);
            write(value, out);
            return out.toString();
        }
    }

    private static Object read(JsonParser parser) {
        JsonToken token = parser.currentToken();
        return switch (token) {
            case START_OBJECT -> readObject(parser);
            case START_ARRAY -> readArray(parser);
            case VALUE_STRING -> new Str(parser.getString());
            // Kept as written rather than parsed into a number: re-formatting
            // would change the bytes the hash is taken over.
            case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> new Raw(parser.getString());
            case VALUE_TRUE -> new Raw("true");
            case VALUE_FALSE -> new Raw("false");
            case VALUE_NULL -> new Raw("null");
            default -> throw new IllegalArgumentException("Unexpected JSON token: " + token);
        };
    }

    private static Map<String, Object> readObject(JsonParser parser) {
        Map<String, Object> members = new TreeMap<>();
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            String name = parser.currentName();
            parser.nextToken();
            members.put(name, read(parser));
        }
        return members;
    }

    private static List<Object> readArray(JsonParser parser) {
        List<Object> items = new ArrayList<>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            items.add(read(parser));
        }
        return items;
    }

    @SuppressWarnings("unchecked")
    private static void write(Object value, StringBuilder out) {
        switch (value) {
            case Map<?, ?> members -> {
                out.append('{');
                boolean first = true;
                for (Map.Entry<String, Object> entry : ((Map<String, Object>) members).entrySet()) {
                    if (!first) {
                        out.append(',');
                    }
                    first = false;
                    writeString(entry.getKey(), out);
                    out.append(':');
                    write(entry.getValue(), out);
                }
                out.append('}');
            }
            case List<?> items -> {
                out.append('[');
                for (int index = 0; index < items.size(); index++) {
                    if (index > 0) {
                        out.append(',');
                    }
                    write(items.get(index), out);
                }
                out.append(']');
            }
            case Str text -> writeString(text.value(), out);
            case Raw raw -> out.append(raw.text());
            default -> throw new IllegalStateException("Unexpected canonical node: " + value);
        }
    }

    private static void writeString(String value, StringBuilder out) {
        out.append('"');
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\f' -> out.append("\\f");
                case '\r' -> out.append("\\r");
                // Escaped by .NET even though JSON does not require it.
                case '"', '&', '\'', '+', '<', '>', '`' -> appendUnicodeEscape(character, out);
                default -> {
                    if (character < 0x20 || character > 0x7E) {
                        appendUnicodeEscape(character, out);
                    } else {
                        out.append(character);
                    }
                }
            }
        }
        out.append('"');
    }

    private static void appendUnicodeEscape(char character, StringBuilder out) {
        out.append("\\u")
                .append(HEX[(character >> 12) & 0xF])
                .append(HEX[(character >> 8) & 0xF])
                .append(HEX[(character >> 4) & 0xF])
                .append(HEX[character & 0xF]);
    }

    private record Str(String value) {
    }

    private record Raw(String text) {
    }
}
