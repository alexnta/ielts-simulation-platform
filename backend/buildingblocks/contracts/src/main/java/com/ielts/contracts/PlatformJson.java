package com.ielts.contracts;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * One JSON dialect for the whole platform.
 *
 * <p>Instants are written the way the .NET host writes them — an explicit
 * {@code +00:00} rather than {@code Z}, and a fraction trimmed of trailing zeros
 * to at most seven digits. Both spellings are valid ISO-8601, but some of these
 * documents are stored and later handed to a client verbatim, so the stored form
 * is what the client sees.
 */
public final class PlatformJson {

    private static final DateTimeFormatter DOTNET_COMPATIBLE = new DateTimeFormatterBuilder()
            .append(DateTimeFormatter.ISO_LOCAL_DATE)
            .appendLiteral('T')
            .appendValue(ChronoField.HOUR_OF_DAY, 2)
            .appendLiteral(':')
            .appendValue(ChronoField.MINUTE_OF_HOUR, 2)
            .appendLiteral(':')
            .appendValue(ChronoField.SECOND_OF_MINUTE, 2)
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 7, true)
            .appendOffset("+HH:MM", "+00:00")
            .toFormatter();

    /** For documents that are stored and for event payloads. */
    public static final ObjectMapper MAPPER = JsonMapper.builder()
            .addModule(timestampModule())
            .build();

    private PlatformJson() {
    }

    public static JacksonModule timestampModule() {
        SimpleModule module = new SimpleModule("ielts-timestamps");
        module.addSerializer(OffsetDateTime.class, new StdSerializer<OffsetDateTime>(OffsetDateTime.class) {
            @Override
            public void serialize(OffsetDateTime value, JsonGenerator generator, SerializationContext context) {
                generator.writeString(DOTNET_COMPATIBLE.format(value));
            }
        });
        return module;
    }
}
