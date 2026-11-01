package com.addisroute.api.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;

public final class RouteSearchEngine {
    public Optional<JourneyResult> findJourney(
            String originStopId,
            String destinationStopId,
            List<DirectedRoute> routes,
            int maxTransfers
    ) {
        return findJourneys(originStopId, destinationStopId, routes, maxTransfers, 1)
                .stream()
                .findFirst();
    }

    public List<JourneyResult> findJourneys(
            String originStopId,
            String destinationStopId,
            List<DirectedRoute> routes,
            int maxTransfers,
            int limit
    ) {
        if (originStopId == null || destinationStopId == null
                || originStopId.isBlank() || destinationStopId.isBlank()
                || originStopId.equals(destinationStopId) || maxTransfers < 0 || limit < 1) {
            return List.of();
        }

        Map<String, List<Edge>> outgoing = new HashMap<>();
        for (DirectedRoute route : routes) {
            List<String> stops = route.stopIds();
            for (int i = 0; i + 1 < stops.size(); i++) {
                outgoing.computeIfAbsent(stops.get(i), ignored -> new ArrayList<>())
                        .add(new Edge(route, stops.get(i + 1)));
            }
        }
        outgoing.values().forEach(edges ->
                edges.sort(Comparator.comparing(edge -> edge.route().routeId())));

        Comparator<Path> pathOrder = Comparator
                .comparingInt(Path::transfers)
                .thenComparingInt(Path::steps)
                .thenComparing(path -> path.routeKey());
        PriorityQueue<Path> queue = new PriorityQueue<>(pathOrder);
        Map<String, List<Path>> bestPaths = new HashMap<>();
        Path start = new Path(originStopId, null, 0, 0, "", List.of(), List.of(originStopId));
        queue.add(start);
        bestPaths.put(stateKey(start.stopId(), start.lastRouteId()), new ArrayList<>(List.of(start)));
        List<Path> destinations = new ArrayList<>();

        while (!queue.isEmpty()) {
            Path current = queue.remove();
            List<Path> pathsAtState = bestPaths.getOrDefault(
                    stateKey(current.stopId(), current.lastRouteId()), List.of());
            if (!pathsAtState.contains(current)) {
                continue;
            }
            if (current.stopId().equals(destinationStopId)) {
                destinations.add(current);
                if (destinations.size() == limit) {
                    return destinations.stream().map(RouteSearchEngine::toJourney).toList();
                }
                continue;
            }

            for (Edge edge : outgoing.getOrDefault(current.stopId(), List.of())) {
                if (current.visitedStops().contains(edge.toStopId())) {
                    continue;
                }
                DirectedRoute route = edge.route();
                boolean changingRoute = current.lastRouteId() != null
                        && !current.lastRouteId().equals(route.routeId());
                int transfers = current.transfers() + (changingRoute ? 1 : 0);
                if (transfers > maxTransfers) {
                    continue;
                }

                int steps = current.steps() + 1;
                String key = stateKey(edge.toStopId(), route.routeId());
                List<Step> pathSteps = new ArrayList<>(current.pathSteps());
                pathSteps.add(new Step(route, current.stopId(), edge.toStopId()));
                String routeKey = current.routeKey().isEmpty()
                        ? route.routeId()
                        : current.routeKey() + "\u0000" + route.routeId();
                List<String> visitedStops = new ArrayList<>(current.visitedStops());
                visitedStops.add(edge.toStopId());
                Path next = new Path(
                        edge.toStopId(), route.routeId(), transfers, steps, routeKey,
                        pathSteps, visitedStops);

                List<Path> candidates = new ArrayList<>(bestPaths.getOrDefault(key, List.of()));
                Path sameRouteSequence = candidates.stream()
                        .filter(path -> path.routeKey().equals(routeKey))
                        .findFirst()
                        .orElse(null);
                if (sameRouteSequence != null) {
                    if (pathOrder.compare(sameRouteSequence, next) <= 0) {
                        continue;
                    }
                    candidates.remove(sameRouteSequence);
                }
                candidates.add(next);
                candidates.sort(pathOrder);
                if (candidates.size() > limit) {
                    candidates.remove(candidates.size() - 1);
                }
                if (!candidates.contains(next)) {
                    continue;
                }
                bestPaths.put(key, candidates);
                queue.add(next);
            }
        }
        return destinations.stream().map(RouteSearchEngine::toJourney).toList();
    }

    private static String stateKey(String stopId, String routeId) {
        return stopId + "\u0000" + (routeId == null ? "" : routeId);
    }

    private static JourneyResult toJourney(Path path) {
        List<JourneyLeg> legs = new ArrayList<>();
        for (Step step : path.pathSteps()) {
            if (legs.isEmpty() || !legs.get(legs.size() - 1).routeId().equals(step.route().routeId())) {
                legs.add(new JourneyLeg(
                        step.route().routeId(),
                        step.route().routeName(),
                        step.route().routeCode(),
                        step.fromStopId(),
                        step.toStopId(),
                        List.of(step.fromStopId(), step.toStopId())
                ));
            } else {
                JourneyLeg previous = legs.remove(legs.size() - 1);
                List<String> stopIds = new ArrayList<>(previous.stopIds());
                stopIds.add(step.toStopId());
                legs.add(new JourneyLeg(
                        previous.routeId(),
                        previous.routeName(),
                        previous.routeCode(),
                        previous.fromStopId(),
                        step.toStopId(),
                        stopIds
                ));
            }
        }
        return new JourneyResult(path.transfers(), path.steps() + 1, legs);
    }

    private record Edge(DirectedRoute route, String toStopId) {}

    private record Step(DirectedRoute route, String fromStopId, String toStopId) {}

    private record Path(
            String stopId,
            String lastRouteId,
            int transfers,
            int steps,
            String routeKey,
            List<Step> pathSteps,
            List<String> visitedStops
    ) {}
}
