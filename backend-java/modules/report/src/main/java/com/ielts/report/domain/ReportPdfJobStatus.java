package com.ielts.report.domain;

/** Ordinal-valued, matching the integer the .NET host wrote to the column. */
public enum ReportPdfJobStatus {

    PENDING(1, "Pending"),
    RUNNING(2, "Running"),
    COMPLETED(3, "Completed"),
    FAILED(4, "Failed");

    private final int dbValue;
    private final String displayName;

    ReportPdfJobStatus(int dbValue, String displayName) {
        this.dbValue = dbValue;
        this.displayName = displayName;
    }

    public int dbValue() {
        return dbValue;
    }

    public String displayName() {
        return displayName;
    }

    public static ReportPdfJobStatus fromDbValue(int value) {
        for (ReportPdfJobStatus status : values()) {
            if (status.dbValue == value) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown PDF job status: " + value);
    }
}
