package com.ielts.catalog.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * The enums persist as the names the .NET host wrote ("Academic", "Published",
 * "MultipleChoice"), while the Java constants keep Java's spelling. Converters
 * bridge the two rather than forcing one side to adopt the other's convention.
 */
public final class CatalogEnumConverters {

    private CatalogEnumConverters() {
    }

    @Converter(autoApply = true)
    public static class ExamTypeConverter implements AttributeConverter<ExamType, String> {

        @Override
        public String convertToDatabaseColumn(ExamType value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public ExamType convertToEntityAttribute(String value) {
            return value == null ? null : ExamType.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class ExamVisibilityConverter implements AttributeConverter<ExamVisibility, String> {

        @Override
        public String convertToDatabaseColumn(ExamVisibility value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public ExamVisibility convertToEntityAttribute(String value) {
            return value == null ? null : ExamVisibility.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class PublicRequestStateConverter implements AttributeConverter<PublicRequestState, String> {

        @Override
        public String convertToDatabaseColumn(PublicRequestState value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public PublicRequestState convertToEntityAttribute(String value) {
            return value == null ? null : PublicRequestState.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class ExamVersionStatusConverter implements AttributeConverter<ExamVersionStatus, String> {

        @Override
        public String convertToDatabaseColumn(ExamVersionStatus value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public ExamVersionStatus convertToEntityAttribute(String value) {
            return value == null ? null : ExamVersionStatus.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class ExamSectionTypeConverter implements AttributeConverter<ExamSectionType, String> {

        @Override
        public String convertToDatabaseColumn(ExamSectionType value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public ExamSectionType convertToEntityAttribute(String value) {
            return value == null ? null : ExamSectionType.fromDisplayName(value);
        }
    }

    @Converter(autoApply = true)
    public static class QuestionTypeConverter implements AttributeConverter<QuestionType, String> {

        @Override
        public String convertToDatabaseColumn(QuestionType value) {
            return value == null ? null : value.displayName();
        }

        @Override
        public QuestionType convertToEntityAttribute(String value) {
            return value == null ? null : QuestionType.fromDisplayName(value);
        }
    }
}
