package com.addisroute.api.importdata;

import com.addisroute.api.importdata.TransitImportRequest.FareRuleRecord;
import com.addisroute.api.importdata.TransitImportRequest.RouteRecord;
import com.addisroute.api.importdata.TransitImportRequest.RouteStopRecord;
import com.addisroute.api.importdata.TransitImportRequest.SourceRecord;
import com.addisroute.api.importdata.TransitImportRequest.StopRecord;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

@Component
public class TransitCsvReader {
    public TransitImportRequest read(
            MultipartFile dataSourcesFile,
            MultipartFile stopsFile,
            MultipartFile routesFile,
            MultipartFile routeStopsFile,
            MultipartFile fareRulesFile
    ) {
        return new TransitImportRequest(
                rows(dataSourcesFile, List.of("source_id", "source_name", "source_type", "source_reference", "license"),
                        record -> new SourceRecord(
                                value(record, "source_id"), value(record, "source_name"), value(record, "source_type"),
                                value(record, "source_reference"), value(record, "license"),
                                instant(record, "retrieved_at"), instant(record, "last_verified_at"), value(record, "notes"))),
                rows(stopsFile, List.of("stop_id", "name", "stop_type", "source_id"),
                        record -> new StopRecord(
                                value(record, "stop_id"), value(record, "name"), value(record, "name_en"),
                                value(record, "name_am"), decimal(record, "latitude"), decimal(record, "longitude"),
                                value(record, "stop_type"), value(record, "area_name"), bool(record, "is_verified"),
                                value(record, "source_id"), instant(record, "last_verified_at"), instant(record, "updated_at"))),
                rows(routesFile, List.of("route_id", "route_name", "transport_mode", "direction", "source_id"),
                        record -> new RouteRecord(
                                value(record, "route_id"), value(record, "route_name"), value(record, "route_code"),
                                value(record, "transport_mode"), value(record, "direction"), value(record, "description"),
                                bool(record, "is_verified"), value(record, "source_id"), instant(record, "updated_at"))),
                rows(routeStopsFile, List.of("route_id", "stop_id", "sequence_number"),
                        record -> new RouteStopRecord(
                                value(record, "route_id"), value(record, "stop_id"), integer(record, "sequence_number"))),
                rows(fareRulesFile, List.of("fare_rule_id", "transport_mode", "calculation_method", "source_id", "effective_from"),
                        record -> new FareRuleRecord(
                                value(record, "fare_rule_id"), value(record, "transport_mode"), value(record, "route_id"),
                                value(record, "calculation_method"), longValue(record, "base_fare_minor"),
                                value(record, "currency_code"), value(record, "parameters"), value(record, "source_id"),
                                instant(record, "effective_from"), instant(record, "effective_until"),
                                bool(record, "is_verified"), instant(record, "updated_at")))
        );
    }

    private static <T> List<T> rows(
            MultipartFile file,
            List<String> requiredHeaders,
            Function<CSVRecord, T> mapper
    ) {
        if (file == null || file.isEmpty()) {
            return List.of();
        }
        try (InputStreamReader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser parser = CSVFormat.DEFAULT.builder()
                     .setHeader()
                     .setSkipHeaderRecord(true)
                     .setIgnoreEmptyLines(true)
                     .setTrim(true)
                     .get()
                     .parse(reader)) {
            List<String> missing = requiredHeaders.stream()
                    .filter(header -> !parser.getHeaderMap().containsKey(header))
                    .toList();
            if (!missing.isEmpty()) {
                throw invalid(file, "CSV is missing required headers: " + String.join(", ", missing));
            }
            List<T> parsed = new ArrayList<>();
            for (CSVRecord record : parser) {
                try {
                    parsed.add(mapper.apply(record));
                } catch (IllegalArgumentException ex) {
                    throw invalid(file, "row " + record.getRecordNumber() + ": " + ex.getMessage());
                }
            }
            return parsed;
        } catch (IOException ex) {
            throw invalid(file, "could not read CSV: " + ex.getMessage());
        }
    }

    private static String value(CSVRecord record, String column) {
        return record.isMapped(column) ? emptyToNull(record.get(column)) : null;
    }

    private static Double decimal(CSVRecord record, String column) {
        String value = value(record, column);
        if (value == null) {
            return null;
        }
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(column + " must be a decimal number");
        }
    }

    private static Integer integer(CSVRecord record, String column) {
        String value = value(record, column);
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(column + " must be an integer");
        }
    }

    private static Long longValue(CSVRecord record, String column) {
        String value = value(record, column);
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(column + " must be an integer");
        }
    }

    private static Boolean bool(CSVRecord record, String column) {
        String value = value(record, column);
        if (value == null) {
            return null;
        }
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        throw new IllegalArgumentException(column + " must be true or false");
    }

    private static Instant instant(CSVRecord record, String column) {
        String value = value(record, column);
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(column + " must be an ISO-8601 UTC timestamp");
        }
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static ImportValidationException invalid(MultipartFile file, String message) {
        String filename = file.getOriginalFilename() == null ? "upload.csv" : file.getOriginalFilename();
        return new ImportValidationException(List.of(new ImportIssue(filename, message)));
    }
}
