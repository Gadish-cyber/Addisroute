package com.addisroute.api.data;

import java.util.List;

public record RouteDetails(
        String routeId,
        String routeName,
        String routeCode,
        String transportMode,
        String direction,
        String description,
        String sourceId,
        List<StopDetails> stops
) {
    public RouteDetails {
        stops = List.copyOf(stops);
    }
}
