package com.addisroute.api.data;

import com.addisroute.api.importdata.ImportIssue;

import java.time.Instant;
import java.util.List;

public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        List<ImportIssue> details
) {}
