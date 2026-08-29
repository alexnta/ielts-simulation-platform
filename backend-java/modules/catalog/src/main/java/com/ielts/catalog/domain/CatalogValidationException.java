package com.ielts.catalog.domain;

import java.util.List;

public class CatalogValidationException extends IllegalStateException {

    private final transient List<String> errors;

    public CatalogValidationException(List<String> errors) {
        super("Exam version cannot be published: " + String.join(" ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> getErrors() {
        return errors;
    }
}
