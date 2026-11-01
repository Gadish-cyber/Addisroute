package com.addisroute.api.data;

import com.addisroute.api.search.DirectedRoute;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Comparator;

@Repository
public class TransitDataRepository {
    private final JdbcTemplate jdbcTemplate;

    public TransitDataRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<StopSearchResult> searchVerifiedStops(String query, int limit) {
        String pattern = "%" + query.trim() + "%";
        List<StopSummary> matches = jdbcTemplate.query(
                """
                SELECT stop_id, name, name_en, name_am, area_name
                FROM stops
                WHERE is_verified = TRUE
                  AND (name ILIKE ? OR name_en ILIKE ? OR name_am ILIKE ? OR area_name ILIKE ?)
                ORDER BY name
                LIMIT ?
                """,
                (resultSet, rowNumber) -> new StopSummary(
                        resultSet.getString("stop_id"),
                        resultSet.getString("name"),
                        resultSet.getString("name_en"),
                        resultSet.getString("name_am"),
                        resultSet.getString("area_name")
                ),
                pattern, pattern, pattern, pattern, limit
        );
        if (matches.isEmpty()) {
            return List.of();
        }

        String placeholders = String.join(",", java.util.Collections.nCopies(matches.size(), "?"));
        Map<String, List<String>> routeLabelsByStop = new LinkedHashMap<>();
        jdbcTemplate.query(
                """
                SELECT rs.stop_id, COALESCE(NULLIF(r.route_code, ''), r.route_name) AS route_label
                FROM route_stops rs
                JOIN transport_routes r ON r.route_id = rs.route_id
                WHERE r.is_verified = TRUE
                  AND rs.stop_id IN (
                """ + placeholders + """
                  )
                  AND EXISTS (
                      SELECT 1 FROM route_stops route_size
                      WHERE route_size.route_id = r.route_id
                      GROUP BY route_size.route_id
                      HAVING COUNT(*) >= 2
                  )
                  AND NOT EXISTS (
                      SELECT 1
                      FROM route_stops unverified_rs
                      JOIN stops unverified_s ON unverified_s.stop_id = unverified_rs.stop_id
                      WHERE unverified_rs.route_id = r.route_id
                        AND unverified_s.is_verified = FALSE
                  )
                ORDER BY rs.stop_id, route_label
                """,
                resultSet -> {
                    routeLabelsByStop.computeIfAbsent(resultSet.getString("stop_id"),
                                    ignored -> new ArrayList<>())
                            .add(resultSet.getString("route_label"));
                },
                matches.stream().map(StopSummary::stopId).toArray()
        );
        return matches.stream()
                .map(stop -> new StopSearchResult(
                        stop.stopId(),
                        stop.name(),
                        stop.nameEn(),
                        stop.nameAm(),
                        stop.areaName(),
                        routeLabelsByStop.getOrDefault(stop.stopId(), List.of())
                ))
                .toList();
    }

    public List<NearbyStopSummary> findNearbyVerifiedStops(
            double latitude, double longitude, int radiusMeters, int limit) {
        double latitudeDelta = radiusMeters / 111_320d;
        double longitudeScale = Math.cos(Math.toRadians(latitude));
        double longitudeDelta = Math.abs(longitudeScale) < 0.000001
                ? 180d : Math.min(180d, latitudeDelta / Math.abs(longitudeScale));
        List<NearbyStopSummary> candidates = jdbcTemplate.query(
                """
                SELECT stop_id, name, name_en, name_am, area_name, latitude, longitude
                FROM stops
                WHERE is_verified = TRUE
                  AND latitude IS NOT NULL AND longitude IS NOT NULL
                  AND latitude BETWEEN ? AND ?
                  AND longitude BETWEEN ? AND ?
                """,
                (resultSet, rowNumber) -> {
                    double stopLatitude = resultSet.getDouble("latitude");
                    double stopLongitude = resultSet.getDouble("longitude");
                    return new NearbyStopSummary(
                            resultSet.getString("stop_id"),
                            resultSet.getString("name"),
                            resultSet.getString("name_en"),
                            resultSet.getString("name_am"),
                            resultSet.getString("area_name"),
                            distanceMeters(latitude, longitude, stopLatitude, stopLongitude)
                    );
                },
                Math.max(-90d, latitude - latitudeDelta),
                Math.min(90d, latitude + latitudeDelta),
                Math.max(-180d, longitude - longitudeDelta),
                Math.min(180d, longitude + longitudeDelta)
        );
        return candidates.stream()
                .filter(stop -> stop.distanceMeters() <= radiusMeters)
                .sorted(Comparator.comparingDouble(NearbyStopSummary::distanceMeters)
                        .thenComparing(NearbyStopSummary::name))
                .limit(limit)
                .toList();
    }

    private static double distanceMeters(double latitude, double longitude,
                                         double otherLatitude, double otherLongitude) {
        double latitudeDelta = Math.toRadians(otherLatitude - latitude);
        double longitudeDelta = Math.toRadians(otherLongitude - longitude);
        double haversine = Math.pow(Math.sin(latitudeDelta / 2), 2)
                + Math.cos(Math.toRadians(latitude)) * Math.cos(Math.toRadians(otherLatitude))
                * Math.pow(Math.sin(longitudeDelta / 2), 2);
        return 6_371_000d * 2 * Math.atan2(Math.sqrt(haversine), Math.sqrt(1 - haversine));
    }

    public boolean isVerifiedStop(String stopId) {
        Boolean found = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM stops WHERE stop_id = ? AND is_verified = TRUE)",
                Boolean.class,
                stopId
        );
        return Boolean.TRUE.equals(found);
    }

    public Optional<StopDetails> findVerifiedStopById(String stopId) {
        List<StopDetails> matches = jdbcTemplate.query(
                """
                SELECT stop_id, name, name_en, name_am, latitude, longitude, stop_type, area_name, source_id
                FROM stops
                WHERE stop_id = ? AND is_verified = TRUE
                """,
                (resultSet, rowNumber) -> new StopDetails(
                        resultSet.getString("stop_id"),
                        resultSet.getString("name"),
                        resultSet.getString("name_en"),
                        resultSet.getString("name_am"),
                        (Double) resultSet.getObject("latitude"),
                        (Double) resultSet.getObject("longitude"),
                        resultSet.getString("stop_type"),
                        resultSet.getString("area_name"),
                        resultSet.getString("source_id")
                ),
                stopId
        );
        return matches.stream().findFirst();
    }

    public List<StopSummary> findVerifiedStopsByIds(List<String> stopIds) {
        String placeholders = String.join(",", java.util.Collections.nCopies(stopIds.size(), "?"));
        return jdbcTemplate.query(
                """
                SELECT stop_id, name, name_en, name_am, area_name
                FROM stops
                WHERE is_verified = TRUE AND stop_id IN (
                """ + placeholders + ")",
                (resultSet, rowNumber) -> new StopSummary(
                        resultSet.getString("stop_id"),
                        resultSet.getString("name"),
                        resultSet.getString("name_en"),
                        resultSet.getString("name_am"),
                        resultSet.getString("area_name")
                ),
                stopIds.toArray()
        );
    }

    public Optional<RouteDetails> findVerifiedRouteById(String routeId) {
        List<RouteRow> matches = jdbcTemplate.query(
                """
                SELECT r.route_id, r.route_name, r.route_code, r.transport_mode, r.direction,
                       r.description, r.source_id
                FROM transport_routes r
                WHERE r.route_id = ?
                  AND r.is_verified = TRUE
                  AND EXISTS (SELECT 1 FROM route_stops rs WHERE rs.route_id = r.route_id)
                  AND NOT EXISTS (
                      SELECT 1
                      FROM route_stops rs
                      JOIN stops s ON s.stop_id = rs.stop_id
                      WHERE rs.route_id = r.route_id AND s.is_verified = FALSE
                  )
                """,
                (resultSet, rowNumber) -> new RouteRow(
                        resultSet.getString("route_id"),
                        resultSet.getString("route_name"),
                        resultSet.getString("route_code"),
                        resultSet.getString("transport_mode"),
                        resultSet.getString("direction"),
                        resultSet.getString("description"),
                        resultSet.getString("source_id")
                ),
                routeId
        );
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        RouteRow route = matches.get(0);
        return Optional.of(new RouteDetails(
                route.routeId(),
                route.routeName(),
                route.routeCode(),
                route.transportMode(),
                route.direction(),
                route.description(),
                route.sourceId(),
                findVerifiedRouteStops(routeId)
        ));
    }

    public List<StopDetails> findVerifiedRouteStops(String routeId) {
        return jdbcTemplate.query(
                """
                SELECT s.stop_id, s.name, s.name_en, s.name_am, s.latitude, s.longitude,
                       s.stop_type, s.area_name, s.source_id
                FROM route_stops rs
                JOIN stops s ON s.stop_id = rs.stop_id
                JOIN transport_routes r ON r.route_id = rs.route_id
                WHERE rs.route_id = ? AND r.is_verified = TRUE AND s.is_verified = TRUE
                ORDER BY rs.sequence_number
                """,
                (resultSet, rowNumber) -> new StopDetails(
                        resultSet.getString("stop_id"),
                        resultSet.getString("name"),
                        resultSet.getString("name_en"),
                        resultSet.getString("name_am"),
                        (Double) resultSet.getObject("latitude"),
                        (Double) resultSet.getObject("longitude"),
                        resultSet.getString("stop_type"),
                        resultSet.getString("area_name"),
                        resultSet.getString("source_id")
                ),
                routeId
        );
    }

    public List<DirectedRoute> findVerifiedRoutes() {
        List<RouteStopRow> rows = jdbcTemplate.query(
                """
                SELECT r.route_id, r.route_name, r.route_code, rs.stop_id
                FROM transport_routes r
                JOIN route_stops rs ON rs.route_id = r.route_id
                JOIN stops s ON s.stop_id = rs.stop_id
                WHERE r.is_verified = TRUE
                  AND NOT EXISTS (
                      SELECT 1
                      FROM route_stops unverified_rs
                      JOIN stops unverified_s ON unverified_s.stop_id = unverified_rs.stop_id
                      WHERE unverified_rs.route_id = r.route_id
                        AND unverified_s.is_verified = FALSE
                  )
                ORDER BY r.route_id, rs.sequence_number
                """,
                (resultSet, rowNumber) -> mapRouteStop(resultSet)
        );

        Map<String, RouteBuilder> routes = new LinkedHashMap<>();
        for (RouteStopRow row : rows) {
            routes.computeIfAbsent(row.routeId(), ignored ->
                    new RouteBuilder(row.routeId(), row.routeName(), row.routeCode()))
                    .stopIds().add(row.stopId());
        }
        return routes.values().stream()
                .filter(route -> route.stopIds().size() >= 2)
                .map(route -> new DirectedRoute(
                        route.routeId(), route.routeName(), route.routeCode(), route.stopIds()))
                .toList();
    }

    private static RouteStopRow mapRouteStop(ResultSet resultSet) throws SQLException {
        return new RouteStopRow(
                resultSet.getString("route_id"),
                resultSet.getString("route_name"),
                resultSet.getString("route_code"),
                resultSet.getString("stop_id")
        );
    }

    private record RouteStopRow(String routeId, String routeName, String routeCode, String stopId) {}

    private record RouteRow(
            String routeId,
            String routeName,
            String routeCode,
            String transportMode,
            String direction,
            String description,
            String sourceId
    ) {}

    private record RouteBuilder(String routeId, String routeName, String routeCode, List<String> stopIds) {
        private RouteBuilder(String routeId, String routeName, String routeCode) {
            this(routeId, routeName, routeCode, new ArrayList<>());
        }
    }
}
