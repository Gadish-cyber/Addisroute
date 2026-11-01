package com.addisroute.api.search;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RouteSearchEngineTest {
    private final RouteSearchEngine engine = new RouteSearchEngine();

    @Test
    void prefersAZeroTransferRouteEvenWhenItHasMoreStops() {
        List<DirectedRoute> routes = List.of(
                new DirectedRoute("direct", "Direct", "D", List.of("A", "B", "C", "D")),
                new DirectedRoute("first", "First", "F", List.of("A", "X")),
                new DirectedRoute("second", "Second", "S", List.of("X", "D"))
        );

        JourneyResult journey = engine.findJourney("A", "D", routes, 2).orElseThrow();

        assertEquals(0, journey.transferCount());
        assertEquals(List.of("direct"), journey.legs().stream().map(JourneyLeg::routeId).toList());
        assertEquals(List.of("A", "B", "C", "D"), journey.legs().get(0).stopIds());
    }

    @Test
    void joinsDirectedRouteLegsAtASharedStop() {
        List<DirectedRoute> routes = List.of(
                new DirectedRoute("one", "Route one", "1", List.of("A", "B", "C")),
                new DirectedRoute("two", "Route two", "2", List.of("C", "D"))
        );

        JourneyResult journey = engine.findJourney("A", "D", routes, 1).orElseThrow();

        assertEquals(1, journey.transferCount());
        assertEquals(List.of("one", "two"), journey.legs().stream().map(JourneyLeg::routeId).toList());
        assertEquals("C", journey.legs().get(0).toStopId());
    }

    @Test
    void doesNotAssumeRoutesRunInReverse() {
        Optional<JourneyResult> journey = engine.findJourney(
                "D", "A",
                List.of(new DirectedRoute("one-way", "One way", null, List.of("A", "B", "D"))),
                2
        );

        assertFalse(journey.isPresent());
    }

    @Test
    void returnsDistinctJourneyOptionsInTransferThenStopOrder() {
        List<DirectedRoute> routes = List.of(
                new DirectedRoute("direct", "Direct", "D", List.of("A", "D")),
                new DirectedRoute("first", "First", "F", List.of("A", "X")),
                new DirectedRoute("second", "Second", "S", List.of("X", "D"))
        );

        List<JourneyResult> journeys = engine.findJourneys("A", "D", routes, 2, 5);

        assertEquals(2, journeys.size());
        assertEquals(0, journeys.get(0).transferCount());
        assertEquals(List.of("direct"), journeys.get(0).legs().stream()
                .map(JourneyLeg::routeId).toList());
        assertEquals(1, journeys.get(1).transferCount());
        assertEquals(List.of("first", "second"), journeys.get(1).legs().stream()
                .map(JourneyLeg::routeId).toList());
    }
}
