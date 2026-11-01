package com.addisroute.api.importdata;

public record ImportSummary(
        String status,
        int dataSourcesImported,
        int stopsImported,
        int routesImported,
        int routeStopsImported,
        int fareRulesImported
) {}
