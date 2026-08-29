package com.ielts.admin.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class AdminRoleConverter implements AttributeConverter<AdminRole, Integer> {

    @Override
    public Integer convertToDatabaseColumn(AdminRole role) {
        return role == null ? null : role.dbValue();
    }

    @Override
    public AdminRole convertToEntityAttribute(Integer value) {
        return value == null ? null : AdminRole.fromDbValue(value);
    }
}
