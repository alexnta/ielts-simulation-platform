package com.ielts.scoring.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

public final class ScoringEnumConverters {

    private ScoringEnumConverters() {
    }

    @Converter(autoApply = true)
    public static class WritingMarkingStatusConverter implements AttributeConverter<WritingMarkingStatus, String> {

        @Override
        public String convertToDatabaseColumn(WritingMarkingStatus value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public WritingMarkingStatus convertToEntityAttribute(String value) {
            return value == null ? null : WritingMarkingStatus.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class WritingMarkingModeConverter implements AttributeConverter<WritingMarkingMode, String> {

        @Override
        public String convertToDatabaseColumn(WritingMarkingMode value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public WritingMarkingMode convertToEntityAttribute(String value) {
            return value == null ? null : WritingMarkingMode.fromDisplayName(value);
        }
    }
}
