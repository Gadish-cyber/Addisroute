package com.example.addisroute;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class TransitApi {
    private static final int TIMEOUT_MILLIS = 8000;
    private final String baseUrl;

    TransitApi(String baseUrl) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    List<Stop> searchStops(String query) throws IOException, JSONException {
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        JSONArray response = new JSONArray(get("/api/v1/stops?q=" + encodedQuery + "&limit=10"));
        List<Stop> stops = new ArrayList<>(response.length());
        for (int i = 0; i < response.length(); i++) {
            JSONObject item = response.getJSONObject(i);
            JSONArray routeLabelsJson = item.optJSONArray("routeLabels");
            List<String> routeLabels = new ArrayList<>();
            if (routeLabelsJson != null) {
                for (int routeIndex = 0; routeIndex < routeLabelsJson.length(); routeIndex++) {
                    routeLabels.add(routeLabelsJson.getString(routeIndex));
                }
            }
            stops.add(new Stop(
                    item.getString("stopId"),
                    item.getString("name"),
                    item.optString("areaName", ""),
                    routeLabels
            ));
        }
        return stops;
    }

    List<NearbyStop> findNearbyStops(double latitude, double longitude)
            throws IOException, JSONException {
        String path = "/api/v1/stops/nearby?latitude=" + latitude
                + "&longitude=" + longitude + "&radiusMeters=3000&limit=20";
        JSONArray response = new JSONArray(get(path));
        List<NearbyStop> stops = new ArrayList<>(response.length());
        for (int i = 0; i < response.length(); i++) {
            JSONObject item = response.getJSONObject(i);
            stops.add(new NearbyStop(
                    item.getString("stopId"),
                    item.getString("name"),
                    item.optDouble("distanceMeters", 0d)
            ));
        }
        return stops;
    }

    Journey searchJourney(String originStopId, String destinationStopId)
            throws IOException, JSONException {
        List<Journey> journeys = searchJourneys(originStopId, destinationStopId);
        return journeys.isEmpty() ? null : journeys.get(0);
    }

    List<Journey> searchJourneys(String originStopId, String destinationStopId)
            throws IOException, JSONException {
        String origin = URLEncoder.encode(originStopId, StandardCharsets.UTF_8.name());
        String destination = URLEncoder.encode(destinationStopId, StandardCharsets.UTF_8.name());
        JSONObject response = new JSONObject(get(
                "/api/v1/journeys?originStopId=" + origin + "&destinationStopId=" + destination));
        JSONArray options = response.optJSONArray("journeys");
        if (options == null) {
            options = new JSONArray();
            if (response.optBoolean("found") && response.has("journey")
                    && !response.isNull("journey")) {
                options.put(response.getJSONObject("journey"));
            }
        }
        List<Journey> journeys = new ArrayList<>(options.length());
        List<String> allStopIds = new ArrayList<>();
        for (int journeyIndex = 0; journeyIndex < options.length(); journeyIndex++) {
            JSONObject journey = options.getJSONObject(journeyIndex);
            JSONArray legsJson = journey.getJSONArray("legs");
            List<Leg> legs = new ArrayList<>(legsJson.length());
            for (int i = 0; i < legsJson.length(); i++) {
                JSONObject leg = legsJson.getJSONObject(i);
                JSONArray stopIdsJson = leg.getJSONArray("stopIds");
                List<String> stopIds = new ArrayList<>(stopIdsJson.length());
                for (int stopIndex = 0; stopIndex < stopIdsJson.length(); stopIndex++) {
                    String stopId = stopIdsJson.getString(stopIndex);
                    stopIds.add(stopId);
                    allStopIds.add(stopId);
                }
                legs.add(new Leg(
                        leg.getString("routeName"),
                        leg.optString("routeCode", ""),
                        stopIds
                ));
            }
            journeys.add(new Journey(
                    journey.getInt("transferCount"),
                    journey.getInt("stopCount"),
                    legs
            ));
        }
        Map<String, String> stopNames = findStopNames(allStopIds);
        for (Journey journey : journeys) {
            for (Leg leg : journey.legs) {
                for (String stopId : leg.stopIds) {
                    leg.stopNames.add(stopNames.getOrDefault(stopId, stopId));
                }
            }
        }
        return journeys;
    }

    private Map<String, String> findStopNames(List<String> stopIds) throws IOException, JSONException {
        Map<String, String> names = new LinkedHashMap<>();
        for (int start = 0; start < stopIds.size(); start += 150) {
            JSONArray ids = new JSONArray();
            int end = Math.min(start + 150, stopIds.size());
            for (int i = start; i < end; i++) {
                ids.put(stopIds.get(i));
            }
            JSONObject request = new JSONObject().put("stopIds", ids);
            JSONArray response = new JSONArray(post("/api/v1/stops/details", request.toString()));
            for (int i = 0; i < response.length(); i++) {
                JSONObject stop = response.getJSONObject(i);
                names.put(stop.getString("stopId"), stop.getString("name"));
            }
        }
        return names;
    }

    private String post(String path, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl + path).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(TIMEOUT_MILLIS);
        connection.setReadTimeout(TIMEOUT_MILLIS);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setDoOutput(true);
        try {
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String response = readBody(stream);
            if (status < 200 || status >= 300) {
                throw new IOException("Transit service returned HTTP " + status);
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private String get(String path) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(baseUrl + path).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(TIMEOUT_MILLIS);
        connection.setReadTimeout(TIMEOUT_MILLIS);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String body = readBody(stream);
            if (status < 200 || status >= 300) {
                throw new IOException("Transit service returned HTTP " + status);
            }
            return body;
        } finally {
            connection.disconnect();
        }
    }

    private String readBody(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                body.append(line);
            }
        }
        return body.toString();
    }

    static final class Stop {
        final String id;
        final String name;
        final String areaName;
        final List<String> routeLabels;

        Stop(String id, String name) {
            this(id, name, "", List.of());
        }

        Stop(String id, String name, String areaName, List<String> routeLabels) {
            this.id = id;
            this.name = name;
            this.areaName = areaName;
            this.routeLabels = List.copyOf(routeLabels);
        }

        @Override
        public String toString() {
            if (!routeLabels.isEmpty()) {
                return name + " · " + String.join(", ", routeLabels);
            }
            if (!areaName.isBlank()) {
                return name + " · " + areaName;
            }
            return name + " · " + id.substring(id.lastIndexOf('/') + 1);
        }
    }

    static final class NearbyStop {
        final String id;
        final String name;
        final double distanceMeters;

        NearbyStop(String id, String name, double distanceMeters) {
            this.id = id;
            this.name = name;
            this.distanceMeters = distanceMeters;
        }
    }

    static final class Journey {
        final int transferCount;
        final int stopCount;
        final List<Leg> legs;

        Journey(int transferCount, int stopCount, List<Leg> legs) {
            this.transferCount = transferCount;
            this.stopCount = stopCount;
            this.legs = List.copyOf(legs);
        }
    }

    static final class Leg {
        final String routeName;
        final String routeCode;
        final int stopCount;
        final List<String> stopIds;
        final List<String> stopNames = new ArrayList<>();

        Leg(String routeName, String routeCode, List<String> stopIds) {
            this.routeName = routeName;
            this.routeCode = routeCode;
            this.stopIds = List.copyOf(stopIds);
            this.stopCount = stopIds.size();
        }
    }
}
