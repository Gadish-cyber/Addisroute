package com.addisroute.api.importdata;

import java.util.List;

public class ImportValidationException extends RuntimeException {
    private final List<ImportIssue> issues;

    public ImportValidationException(List<ImportIssue> issues) {
        super("Import validation failed");
        this.issues = List.copyOf(issues);
    }

    public List<ImportIssue> issues() {
        return issues;
    }
}
