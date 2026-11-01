package com.addisroute.api.search;

import java.util.List;

public record JourneyLeg(
        String routeId,
        String routeName,
        String routeCode,
        String fromStopId,
        String toStopId,
        List<String> stopIds
) {
    public JourneyLeg {
        stopIds = List.copyOf(stopIds);
    }
}
