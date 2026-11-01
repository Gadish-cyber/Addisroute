package com.addisroute.api.importdata;

import java.time.Instant;
import java.util.List;

public record TransitImportRequest(
        List<SourceRecord> dataSources,
        List<StopRecord> stops,
        List<RouteRecord> routes,
        List<RouteStopRecord> routeStops,
        List<FareRuleRecord> fareRules
) {
    public TransitImportRequest {
        dataSources = dataSources == null ? List.of() : List.copyOf(dataSources);
        stops = stops == null ? List.of() : List.copyOf(stops);
        routes = routes == null ? List.of() : List.copyOf(routes);
        routeStops = routeStops == null ? List.of() : List.copyOf(routeStops);
        fareRules = fareRules == null ? List.of() : List.copyOf(fareRules);
    }

    public record SourceRecord(
            String sourceId,
            String sourceName,
            String sourceType,
            String sourceReference,
            String license,
            Instant retrievedAt,
            Instant lastVerifiedAt,
            String notes
    ) {}

    public record StopRecord(
            String stopId,
            String name,
            String nameEn,
            String nameAm,
            Double latitude,
            Double longitude,
            String stopType,
            String areaName,
            Boolean isVerified,
            String sourceId,
            Instant lastVerifiedAt,
            Instant updatedAt
    ) {}

    public record RouteRecord(
            String routeId,
            String routeName,
            String routeCode,
            String transportMode,
            String direction,
            String description,
            Boolean isVerified,
            String sourceId,
            Instant updatedAt
    ) {}

    public record RouteStopRecord(String routeId, String stopId, Integer sequenceNumber) {}

    public record FareRuleRecord(
            String fareRuleId,
            String transportMode,
            String routeId,
            String calculationMethod,
            Long baseFareMinor,
            String currencyCode,
            String parameters,
            String sourceId,
            Instant effectiveFrom,
            Instant effectiveUntil,
            Boolean isVerified,
            Instant updatedAt
    ) {}
}
