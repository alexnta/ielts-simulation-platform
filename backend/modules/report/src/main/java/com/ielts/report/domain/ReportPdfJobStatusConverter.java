package com.ielts.report.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class ReportPdfJobStatusConverter implements AttributeConverter<ReportPdfJobStatus, Integer> {

    @Override
    public Integer convertToDatabaseColumn(ReportPdfJobStatus value) {
        return value == null ? null : value.dbValue();
    }

    @Override
    public ReportPdfJobStatus convertToEntityAttribute(Integer value) {
        return value == null ? null : ReportPdfJobStatus.fromDbValue(value);
    }
}
