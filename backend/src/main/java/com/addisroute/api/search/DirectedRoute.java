package com.addisroute.api.search;

import java.util.List;

public record DirectedRoute(String routeId, String routeName, String routeCode, List<String> stopIds) {
    public DirectedRoute {
        stopIds = List.copyOf(stopIds);
    }
}
