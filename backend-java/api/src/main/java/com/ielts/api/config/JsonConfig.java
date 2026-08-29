package com.ielts.api.config;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;

@Configuration
public class JsonConfig {

    /**
     * Writes instants the way the .NET host does: an explicit {@code +00:00}
     * rather than {@code Z}, and a fraction trimmed of trailing zeros to at most
     * seven digits. Both spellings are valid ISO-8601 and the SPA reads either,
     * but keeping them identical means a response diff between the two hosts
     * shows only real differences.
     */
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

    @Bean
    JacksonModule dotNetCompatibleTimestamps() {
        SimpleModule module = new SimpleModule("dotnet-compatible-timestamps");
        module.addSerializer(OffsetDateTime.class, new StdSerializer<OffsetDateTime>(OffsetDateTime.class) {
            @Override
            public void serialize(OffsetDateTime value, JsonGenerator generator, SerializationContext context) {
                generator.writeString(DOTNET_COMPATIBLE.format(value));
            }
        });
        return module;
    }
}
