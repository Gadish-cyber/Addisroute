package com.addisroute.api.data;

import com.addisroute.api.search.JourneyResult;

import java.util.List;

public record JourneySearchResponse(
        String originStopId,
        String destinationStopId,
        boolean found,
        JourneyResult journey,
        List<JourneyResult> journeys
) {
    public JourneySearchResponse {
        journeys = List.copyOf(journeys);
    }
}
