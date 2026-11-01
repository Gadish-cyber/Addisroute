package com.addisroute.api.importdata;

import com.addisroute.api.importdata.TransitImportRequest.FareRuleRecord;
import com.addisroute.api.importdata.TransitImportRequest.RouteRecord;
import com.addisroute.api.importdata.TransitImportRequest.RouteStopRecord;
import com.addisroute.api.importdata.TransitImportRequest.SourceRecord;
import com.addisroute.api.importdata.TransitImportRequest.StopRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class TransitImportService {
    private final JdbcTemplate jdbcTemplate;

    public TransitImportService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public ImportSummary importData(TransitImportRequest request) {
        List<ImportIssue> issues = validate(request);
        if (!issues.isEmpty()) {
            throw new ImportValidationException(issues);
        }

        request.dataSources().forEach(source -> jdbcTemplate.update(
                """
                INSERT INTO data_sources
                    (source_id, source_name, source_type, source_reference, license,
                     retrieved_at, last_verified_at, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                source.sourceId().trim(), source.sourceName().trim(), source.sourceType().trim(),
                source.sourceReference().trim(), source.license().trim(),
                timestamp(source.retrievedAt()), timestamp(source.lastVerifiedAt()), source.notes()
        ));

        request.stops().forEach(stop -> jdbcTemplate.update(
                """
                INSERT INTO stops
                    (stop_id, name, name_en, name_am, latitude, longitude, stop_type, area_name,
                     is_verified, source_id, last_verified_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                stop.stopId().trim(), stop.name().trim(), stop.nameEn(), stop.nameAm(),
                stop.latitude(), stop.longitude(), stop.stopType().trim(), stop.areaName(),
                Boolean.TRUE.equals(stop.isVerified()), stop.sourceId().trim(),
                timestamp(stop.lastVerifiedAt()), timestamp(stop.updatedAt())
        ));

        request.routes().forEach(route -> jdbcTemplate.update(
                """
                INSERT INTO transport_routes
                    (route_id, route_name, route_code, transport_mode, direction, description,
                     is_verified, source_id, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                route.routeId().trim(), route.routeName().trim(), route.routeCode(),
                route.transportMode().trim(), route.direction().trim(), route.description(),
                Boolean.TRUE.equals(route.isVerified()), route.sourceId().trim(),
                timestamp(route.updatedAt())
        ));

        request.routeStops().forEach(routeStop -> jdbcTemplate.update(
                "INSERT INTO route_stops (route_id, stop_id, sequence_number) VALUES (?, ?, ?)",
                routeStop.routeId().trim(), routeStop.stopId().trim(), routeStop.sequenceNumber()
        ));

        request.fareRules().forEach(fare -> jdbcTemplate.update(
                """
                INSERT INTO fare_rules
                    (fare_rule_id, transport_mode, route_id, calculation_method, base_fare_minor,
                     currency_code, parameters, source_id, effective_from, effective_until,
                     is_verified, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                fare.fareRuleId().trim(), fare.transportMode().trim(), blankToNull(fare.routeId()),
                fare.calculationMethod().trim(), fare.baseFareMinor(), blankToNull(fare.currencyCode()),
                blankToNull(fare.parameters()), fare.sourceId().trim(),
                timestamp(fare.effectiveFrom()), timestamp(fare.effectiveUntil()),
                Boolean.TRUE.equals(fare.isVerified()), timestamp(fare.updatedAt())
        ));

        return new ImportSummary(
                "imported",
                request.dataSources().size(),
                request.stops().size(),
                request.routes().size(),
                request.routeStops().size(),
                request.fareRules().size()
        );
    }

    private List<ImportIssue> validate(TransitImportRequest request) {
        List<ImportIssue> issues = new ArrayList<>();
        if (request.dataSources().isEmpty() && request.stops().isEmpty() && request.routes().isEmpty()
                && request.routeStops().isEmpty() && request.fareRules().isEmpty()) {
            issues.add(new ImportIssue("records", "provide at least one record to import"));
        }
        checkDuplicateIds(request.dataSources(), SourceRecord::sourceId, "dataSources", "sourceId", issues);
        checkDuplicateIds(request.stops(), StopRecord::stopId, "stops", "stopId", issues);
        checkDuplicateIds(request.routes(), RouteRecord::routeId, "routes", "routeId", issues);
        checkDuplicateIds(request.fareRules(), FareRuleRecord::fareRuleId, "fareRules", "fareRuleId", issues);

        Map<String, String> importedSourceTypes = request.dataSources().stream()
                .filter(record -> hasText(record.sourceId()) && hasText(record.sourceType()))
                .collect(Collectors.toMap(
                        record -> record.sourceId().trim(),
                        record -> record.sourceType().trim(),
                        (first, ignored) -> first
                ));
        Set<String> sourceIds = request.dataSources().stream()
                .map(SourceRecord::sourceId).filter(TransitImportService::hasText).map(String::trim)
                .collect(Collectors.toCollection(HashSet::new));
        Set<String> stopIds = request.stops().stream()
                .map(StopRecord::stopId).filter(TransitImportService::hasText).map(String::trim)
                .collect(Collectors.toCollection(HashSet::new));
        Set<String> routeIds = request.routes().stream()
                .map(RouteRecord::routeId).filter(TransitImportService::hasText).map(String::trim)
                .collect(Collectors.toCollection(HashSet::new));

        validateSources(request.dataSources(), issues);
        validateStops(request.stops(), sourceIds, importedSourceTypes, issues);
        validateRoutes(request.routes(), sourceIds, importedSourceTypes, issues);
        validateRouteStops(request.routeStops(), routeIds, stopIds, issues);
        validateVerifiedRoutes(request, issues);
        validateFares(request.fareRules(), sourceIds, importedSourceTypes, routeIds, issues);
        return issues;
    }

    private void validateVerifiedRoutes(TransitImportRequest request, List<ImportIssue> issues) {
        Map<String, Boolean> importedStopVerification = request.stops().stream()
                .filter(stop -> hasText(stop.stopId()))
                .collect(Collectors.toMap(
                        stop -> stop.stopId().trim(),
                        stop -> Boolean.TRUE.equals(stop.isVerified()),
                        (first, ignored) -> first
                ));
        for (int i = 0; i < request.routes().size(); i++) {
            RouteRecord route = request.routes().get(i);
            if (!Boolean.TRUE.equals(route.isVerified())) {
                continue;
            }
            boolean allStopsVerified = request.routeStops().stream()
                    .filter(routeStop -> route.routeId() != null
                            && hasText(routeStop.routeId())
                            && route.routeId().trim().equals(routeStop.routeId().trim()))
                    .allMatch(routeStop -> isVerifiedStop(routeStop.stopId(), importedStopVerification));
            if (!allStopsVerified || request.routeStops().stream()
                    .noneMatch(routeStop -> route.routeId() != null
                            && hasText(routeStop.routeId())
                            && route.routeId().trim().equals(routeStop.routeId().trim()))) {
                issues.add(new ImportIssue(
                        "routes[" + i + "].isVerified",
                        "all ordered stops must be verified before the route can be verified"
                ));
            }
        }
    }

    private boolean isVerifiedStop(String stopId, Map<String, Boolean> importedStopVerification) {
        if (!hasText(stopId)) {
            return false;
        }
        Boolean importedValue = importedStopVerification.get(stopId.trim());
        if (importedValue != null) {
            return importedValue;
        }
        Boolean found = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM stops WHERE stop_id = ? AND is_verified = TRUE)",
                Boolean.class,
                stopId.trim()
        );
        return Boolean.TRUE.equals(found);
    }

    private void validateSources(List<SourceRecord> records, List<ImportIssue> issues) {
        for (int i = 0; i < records.size(); i++) {
            SourceRecord record = records.get(i);
            String prefix = "dataSources[" + i + "].";
            required(record.sourceId(), prefix + "sourceId", issues);
            required(record.sourceName(), prefix + "sourceName", issues);
            required(record.sourceType(), prefix + "sourceType", issues);
            required(record.sourceReference(), prefix + "sourceReference", issues);
            required(record.license(), prefix + "license", issues);
            maxLength(record.sourceId(), 120, prefix + "sourceId", issues);
            maxLength(record.sourceName(), 255, prefix + "sourceName", issues);
            maxLength(record.sourceType(), 80, prefix + "sourceType", issues);
            checkAvailableId("data_sources", "source_id", record.sourceId(), prefix + "sourceId", issues);
        }
    }

    private void validateStops(
            List<StopRecord> records,
            Set<String> sourceIds,
            Map<String, String> importedSourceTypes,
            List<ImportIssue> issues
    ) {
        for (int i = 0; i < records.size(); i++) {
            StopRecord record = records.get(i);
            String prefix = "stops[" + i + "].";
            required(record.stopId(), prefix + "stopId", issues);
            required(record.name(), prefix + "name", issues);
            required(record.stopType(), prefix + "stopType", issues);
            requireSource(record.sourceId(), sourceIds, prefix + "sourceId", issues);
            maxLength(record.stopId(), 120, prefix + "stopId", issues);
            maxLength(record.name(), 255, prefix + "name", issues);
            maxLength(record.nameEn(), 255, prefix + "nameEn", issues);
            maxLength(record.nameAm(), 255, prefix + "nameAm", issues);
            maxLength(record.stopType(), 80, prefix + "stopType", issues);
            maxLength(record.areaName(), 255, prefix + "areaName", issues);
            maxLength(record.sourceId(), 120, prefix + "sourceId", issues);
            checkAvailableId("stops", "stop_id", record.stopId(), prefix + "stopId", issues);
            if ((record.latitude() == null) != (record.longitude() == null)) {
                issues.add(new ImportIssue(prefix + "coordinates", "latitude and longitude must both be provided or both be empty"));
            }
            if (record.latitude() != null
                    && (record.latitude() < -90 || record.latitude() > 90
                    || !Double.isFinite(record.latitude()))) {
                issues.add(new ImportIssue(prefix + "latitude", "must be between -90 and 90"));
            }
            if (record.longitude() != null
                    && (record.longitude() < -180 || record.longitude() > 180
                    || !Double.isFinite(record.longitude()))) {
                issues.add(new ImportIssue(prefix + "longitude", "must be between -180 and 180"));
            }
            if (Boolean.TRUE.equals(record.isVerified())
                    && isDemonstrationSource(record.sourceId(), importedSourceTypes)) {
                issues.add(new ImportIssue(prefix + "isVerified", "demonstration data cannot be marked verified"));
            }
        }
    }

    private void validateRoutes(
            List<RouteRecord> records,
            Set<String> sourceIds,
            Map<String, String> importedSourceTypes,
            List<ImportIssue> issues
    ) {
        for (int i = 0; i < records.size(); i++) {
            RouteRecord record = records.get(i);
            String prefix = "routes[" + i + "].";
            required(record.routeId(), prefix + "routeId", issues);
            required(record.routeName(), prefix + "routeName", issues);
            required(record.transportMode(), prefix + "transportMode", issues);
            required(record.direction(), prefix + "direction", issues);
            requireSource(record.sourceId(), sourceIds, prefix + "sourceId", issues);
            maxLength(record.routeId(), 120, prefix + "routeId", issues);
            maxLength(record.routeName(), 255, prefix + "routeName", issues);
            maxLength(record.routeCode(), 120, prefix + "routeCode", issues);
            maxLength(record.transportMode(), 80, prefix + "transportMode", issues);
            maxLength(record.direction(), 120, prefix + "direction", issues);
            maxLength(record.sourceId(), 120, prefix + "sourceId", issues);
            checkAvailableId("transport_routes", "route_id", record.routeId(), prefix + "routeId", issues);
            if (Boolean.TRUE.equals(record.isVerified())
                    && isDemonstrationSource(record.sourceId(), importedSourceTypes)) {
                issues.add(new ImportIssue(prefix + "isVerified", "demonstration data cannot be marked verified"));
            }
        }
    }

    private void validateRouteStops(
            List<RouteStopRecord> records,
            Set<String> routeIds,
            Set<String> stopIds,
            List<ImportIssue> issues
    ) {
        Map<String, List<Integer>> sequencesByRoute = new HashMap<>();
        Set<String> routeSequencePairs = new HashSet<>();
        for (int i = 0; i < records.size(); i++) {
            RouteStopRecord record = records.get(i);
            String prefix = "routeStops[" + i + "].";
            required(record.routeId(), prefix + "routeId", issues);
            required(record.stopId(), prefix + "stopId", issues);
            maxLength(record.routeId(), 120, prefix + "routeId", issues);
            maxLength(record.stopId(), 120, prefix + "stopId", issues);
            if (!hasText(record.routeId()) || !existsOrImported("transport_routes", "route_id", record.routeId(), routeIds)) {
                issues.add(new ImportIssue(prefix + "routeId", "references a route that is not present"));
            }
            if (!hasText(record.stopId()) || !existsOrImported("stops", "stop_id", record.stopId(), stopIds)) {
                issues.add(new ImportIssue(prefix + "stopId", "references a stop that is not present"));
            }
            if (record.sequenceNumber() == null || record.sequenceNumber() < 0) {
                issues.add(new ImportIssue(prefix + "sequenceNumber", "must be a non-negative integer"));
            } else if (hasText(record.routeId())) {
                String routeId = record.routeId().trim();
                sequencesByRoute.computeIfAbsent(routeId, ignored -> new ArrayList<>()).add(record.sequenceNumber());
                String pair = routeId + "\u0000" + record.sequenceNumber();
                if (!routeSequencePairs.add(pair)) {
                    issues.add(new ImportIssue(prefix + "sequenceNumber", "duplicates a sequence number for this route"));
                }
                Integer existing = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM route_stops WHERE route_id = ? AND sequence_number = ?",
                        Integer.class, routeId, record.sequenceNumber());
                if (existing != null && existing > 0) {
                    issues.add(new ImportIssue(prefix + "sequenceNumber", "already exists for this route"));
                }
            }
        }
        sequencesByRoute.forEach((routeId, sequences) -> {
            sequences.sort(Integer::compareTo);
            if (sequences.size() < 2) {
                issues.add(new ImportIssue("routeStops[" + routeId + "]", "a route requires at least two ordered stops"));
            }
            for (int i = 0; i < sequences.size(); i++) {
                if (sequences.get(i) != i) {
                    issues.add(new ImportIssue(
                            "routeStops[" + routeId + "]",
                            "sequence numbers must be contiguous and start at 0"
                    ));
                    break;
                }
            }
        });
        for (String routeId : routeIds) {
            if (!sequencesByRoute.containsKey(routeId)) {
                issues.add(new ImportIssue("routes[" + routeId + "]", "requires at least two routeStops in this import"));
            }
        }
    }

    private void validateFares(
            List<FareRuleRecord> records,
            Set<String> sourceIds,
            Map<String, String> importedSourceTypes,
            Set<String> routeIds,
            List<ImportIssue> issues
    ) {
        for (int i = 0; i < records.size(); i++) {
            FareRuleRecord record = records.get(i);
            String prefix = "fareRules[" + i + "].";
            required(record.fareRuleId(), prefix + "fareRuleId", issues);
            required(record.transportMode(), prefix + "transportMode", issues);
            required(record.calculationMethod(), prefix + "calculationMethod", issues);
            required(record.sourceId(), prefix + "sourceId", issues);
            maxLength(record.fareRuleId(), 120, prefix + "fareRuleId", issues);
            maxLength(record.transportMode(), 80, prefix + "transportMode", issues);
            maxLength(record.routeId(), 120, prefix + "routeId", issues);
            maxLength(record.calculationMethod(), 120, prefix + "calculationMethod", issues);
            maxLength(record.currencyCode(), 3, prefix + "currencyCode", issues);
            maxLength(record.sourceId(), 120, prefix + "sourceId", issues);
            if (record.effectiveFrom() == null) {
                issues.add(new ImportIssue(prefix + "effectiveFrom", "is required as an ISO-8601 timestamp"));
            }
            requireSource(record.sourceId(), sourceIds, prefix + "sourceId", issues);
            checkAvailableId("fare_rules", "fare_rule_id", record.fareRuleId(), prefix + "fareRuleId", issues);
            if (hasText(record.routeId())
                    && !existsOrImported("transport_routes", "route_id", record.routeId(), routeIds)) {
                issues.add(new ImportIssue(prefix + "routeId", "references a route that is not present"));
            }
            boolean hasAmount = record.baseFareMinor() != null;
            boolean hasCurrency = hasText(record.currencyCode());
            if (hasAmount != hasCurrency) {
                issues.add(new ImportIssue(prefix + "baseFareMinor/currencyCode", "must be provided together"));
            }
            if (record.baseFareMinor() != null && record.baseFareMinor() < 0) {
                issues.add(new ImportIssue(prefix + "baseFareMinor", "must be zero or greater"));
            }
            if (hasText(record.currencyCode()) && !record.currencyCode().matches("[A-Z]{3}")) {
                issues.add(new ImportIssue(prefix + "currencyCode", "must be a three-letter uppercase currency code"));
            }
            if (record.baseFareMinor() == null && !hasText(record.parameters())) {
                issues.add(new ImportIssue(prefix + "fareInformation", "provide a base fare and currency or documented calculation parameters"));
            }
            if (record.effectiveFrom() != null && record.effectiveUntil() != null
                    && !record.effectiveUntil().isAfter(record.effectiveFrom())) {
                issues.add(new ImportIssue(prefix + "effectiveUntil", "must be later than effectiveFrom"));
            }
            if (Boolean.TRUE.equals(record.isVerified())
                    && isDemonstrationSource(record.sourceId(), importedSourceTypes)) {
                issues.add(new ImportIssue(prefix + "isVerified", "demonstration data cannot be marked verified"));
            }
        }
    }

    private boolean isDemonstrationSource(String sourceId, Map<String, String> importedSourceTypes) {
        if (!hasText(sourceId)) {
            return false;
        }
        String id = sourceId.trim();
        String type = importedSourceTypes.get(id);
        if (type == null && exists("data_sources", "source_id", id)) {
            type = jdbcTemplate.queryForObject(
                    "SELECT source_type FROM data_sources WHERE source_id = ?", String.class, id);
        }
        return type != null && type.equalsIgnoreCase("DEMONSTRATION");
    }

    private void requireSource(String sourceId, Set<String> importedIds, String field, List<ImportIssue> issues) {
        required(sourceId, field, issues);
        if (!hasText(sourceId) || !existsOrImported("data_sources", "source_id", sourceId, importedIds)) {
            issues.add(new ImportIssue(field, "must reference a data source included in this import or already stored"));
        }
    }

    private boolean existsOrImported(String table, String column, String value, Set<String> importedIds) {
        return importedIds.contains(value.trim()) || exists(table, column, value.trim());
    }

    private void checkAvailableId(String table, String column, String value, String field, List<ImportIssue> issues) {
        if (hasText(value) && exists(table, column, value.trim())) {
            issues.add(new ImportIssue(field, "already exists; imports do not overwrite existing records"));
        }
    }

    private boolean exists(String table, String column, String value) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?",
                Integer.class,
                value
        );
        return count != null && count > 0;
    }

    private static <T> void checkDuplicateIds(
            List<T> records,
            Function<T, String> id,
            String group,
            String field,
            List<ImportIssue> issues
    ) {
        Map<String, Long> counts = records.stream()
                .map(id)
                .filter(TransitImportService::hasText)
                .map(String::trim)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        counts.forEach((value, count) -> {
            if (count > 1) {
                issues.add(new ImportIssue(group + "." + field, "duplicate ID in import: " + value));
            }
        });
    }

    private static void required(String value, String field, List<ImportIssue> issues) {
        if (!hasText(value)) {
            issues.add(new ImportIssue(field, "is required"));
        }
    }

    private static void maxLength(String value, int maxLength, String field, List<ImportIssue> issues) {
        if (value != null && value.length() > maxLength) {
            issues.add(new ImportIssue(field, "must be at most " + maxLength + " characters"));
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static OffsetDateTime timestamp(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    private static String blankToNull(String value) {
        return hasText(value) ? value.trim() : null;
    }
}
