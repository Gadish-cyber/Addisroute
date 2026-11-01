package com.addisroute.api.search;

import java.util.List;

public record JourneyResult(int transferCount, int stopCount, List<JourneyLeg> legs) {
    public JourneyResult {
        legs = List.copyOf(legs);
    }
}
