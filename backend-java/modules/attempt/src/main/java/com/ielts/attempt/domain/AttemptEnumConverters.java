package com.ielts.attempt.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

public final class AttemptEnumConverters {

    private AttemptEnumConverters() {
    }

    @Converter(autoApply = true)
    public static class AttemptStatusConverter implements AttributeConverter<AttemptStatus, String> {

        @Override
        public String convertToDatabaseColumn(AttemptStatus value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public AttemptStatus convertToEntityAttribute(String value) {
            return value == null ? null : AttemptStatus.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class TestSessionStatusConverter implements AttributeConverter<TestSessionStatus, String> {

        @Override
        public String convertToDatabaseColumn(TestSessionStatus value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public TestSessionStatus convertToEntityAttribute(String value) {
            return value == null ? null : TestSessionStatus.fromDisplayName(value);
        }
    }
}
