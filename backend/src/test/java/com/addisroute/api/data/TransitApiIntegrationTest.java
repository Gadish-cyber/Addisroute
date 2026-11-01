package com.addisroute.api.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:addisroute-api-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.flyway.enabled=false",
                "spring.sql.init.mode=always",
                "addisroute.import.api-token=test-import-token"
        }
)
@AutoConfigureMockMvc
class TransitApiIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM route_stops");
        jdbcTemplate.update("DELETE FROM fare_rules");
        jdbcTemplate.update("DELETE FROM transport_routes");
        jdbcTemplate.update("DELETE FROM stops");
        jdbcTemplate.update("DELETE FROM data_sources");
        jdbcTemplate.update("""
                INSERT INTO data_sources (source_id, source_name, source_type, source_reference, license)
                VALUES ('fixture-source', 'Test fixture', 'TEST', 'test-only', 'test-only')
                """);
        jdbcTemplate.update("""
                INSERT INTO stops (stop_id, name, name_en, name_am, stop_type, is_verified, source_id)
                VALUES
                    ('a', 'Alpha', 'Alpha', NULL, 'TEST', TRUE, 'fixture-source'),
                    ('b', 'Bravo', 'Bravo', NULL, 'TEST', TRUE, 'fixture-source'),
                    ('c', 'Charlie', 'Charlie', NULL, 'TEST', TRUE, 'fixture-source'),
                    ('d', 'Delta', 'Delta', NULL, 'TEST', TRUE, 'fixture-source'),
                    ('unknown-route-stop', 'Echo', 'Echo', NULL, 'TEST', TRUE, 'fixture-source')
                """);
        jdbcTemplate.update("""
                INSERT INTO transport_routes
                    (route_id, route_name, route_code, transport_mode, direction, is_verified, source_id)
                VALUES
                    ('route-one', 'Test route one', 'AB101', 'TEST', 'northbound', TRUE, 'fixture-source'),
                    ('route-two', 'Test route two', 'AB102', 'TEST', 'eastbound', TRUE, 'fixture-source')
                """);
        jdbcTemplate.update("""
                INSERT INTO route_stops (route_id, stop_id, sequence_number)
                VALUES
                    ('route-one', 'a', 0),
                    ('route-one', 'b', 1),
                    ('route-one', 'c', 2),
                    ('route-two', 'c', 0),
                    ('route-two', 'd', 1)
                """);
        jdbcTemplate.update("UPDATE stops SET latitude = 9.0, longitude = 38.0 WHERE stop_id = 'a'");
        jdbcTemplate.update("UPDATE stops SET latitude = 9.001, longitude = 38.0 WHERE stop_id = 'b'");
        jdbcTemplate.update("UPDATE stops SET latitude = 9.1, longitude = 38.0 WHERE stop_id = 'c'");
        jdbcTemplate.update("UPDATE stops SET latitude = 9.002, longitude = 38.0 WHERE stop_id = 'd'");
    }

    @Test
    void searchesStopsAndRetrievesStopDetails() throws Exception {
        mockMvc.perform(get("/api/v1/stops").param("q", "alp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].stopId", is("a")))
                .andExpect(jsonPath("$[0].routeLabels", contains("AB101")));

        mockMvc.perform(get("/api/v1/stops/a"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("Alpha")))
                .andExpect(jsonPath("$.sourceId", is("fixture-source")));
    }

    @Test
    void findsNearbyVerifiedStopsByDistanceAndValidatesRadius() throws Exception {
        mockMvc.perform(get("/api/v1/stops/nearby")
                        .param("latitude", "9.0")
                        .param("longitude", "38.0")
                        .param("radiusMeters", "500")
                        .param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].stopId", is("a")))
                .andExpect(jsonPath("$[1].stopId", is("b")));

        mockMvc.perform(get("/api/v1/stops/nearby")
                        .param("latitude", "91")
                        .param("longitude", "38"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/stops/nearby")
                        .param("latitude", "9")
                        .param("longitude", "38")
                        .param("radiusMeters", "50000"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void healthCheckConfirmsDatabaseConnectivity() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("ok")))
                .andExpect(jsonPath("$.database", is("connected")));
    }

    @Test
    void looksUpMultipleVerifiedStopsForNamedJourneyLegs() throws Exception {
        mockMvc.perform(post("/api/v1/stops/details")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"stopIds":["c","a","unknown"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].stopId", hasItems("a", "c")));

        mockMvc.perform(post("/api/v1/stops/details")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"stopIds":[]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void retrievesRouteAndItsStopsInSequenceOrder() throws Exception {
        mockMvc.perform(get("/api/v1/routes/route-one"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routeName", is("Test route one")))
                .andExpect(jsonPath("$.stops[*].stopId", contains("a", "b", "c")));

        mockMvc.perform(get("/api/v1/routes/route-one/stops"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].stopId", contains("a", "b", "c")));
    }

    @Test
    void findsDirectAndTransferJourneys() throws Exception {
        mockMvc.perform(get("/api/v1/journeys")
                        .param("originStopId", "a")
                        .param("destinationStopId", "c"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found", is(true)))
                .andExpect(jsonPath("$.journey.transferCount", is(0)))
                .andExpect(jsonPath("$.journey.legs[0].routeId", is("route-one")));

        jdbcTemplate.update("""
                INSERT INTO transport_routes
                    (route_id, route_name, route_code, transport_mode, direction, is_verified, source_id)
                VALUES ('route-direct', 'Direct test route', 'AB100', 'TEST', 'direct', TRUE, 'fixture-source')
                """);
        jdbcTemplate.update("""
                INSERT INTO route_stops (route_id, stop_id, sequence_number)
                VALUES ('route-direct', 'a', 0), ('route-direct', 'd', 1)
                """);

        mockMvc.perform(get("/api/v1/journeys")
                        .param("originStopId", "a")
                        .param("destinationStopId", "d"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found", is(true)))
                .andExpect(jsonPath("$.journey.transferCount", is(0)))
                .andExpect(jsonPath("$.journey.legs[*].routeId", contains("route-direct")))
                .andExpect(jsonPath("$.journeys", hasSize(2)))
                .andExpect(jsonPath("$.journeys[1].transferCount", is(1)))
                .andExpect(jsonPath("$.journeys[1].legs[*].routeId",
                        contains("route-one", "route-two")));
    }

    @Test
    void returnsNotFoundForUnknownRecordsAndFoundFalseWhenNoRouteExists() throws Exception {
        mockMvc.perform(get("/api/v1/stops/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", is("Verified stop not found")));
        mockMvc.perform(get("/api/v1/routes/missing"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/journeys")
                        .param("originStopId", "missing")
                        .param("destinationStopId", "a"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/journeys")
                        .param("originStopId", "a")
                        .param("destinationStopId", "unknown-route-stop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found", is(false)))
                .andExpect(jsonPath("$.journey").doesNotExist());
    }

    @Test
    void importsCsvAtomicallyWithSummaryAndRequiresConfiguredToken() throws Exception {
        MockMultipartFile source = csv("dataSources", "data_sources.csv",
                "source_id,source_name,source_type,source_reference,license\n"
                        + "demo-source,\"Fixture, source\",DEMONSTRATION,test-fixture,test-only\n");
        MockMultipartFile stops = csv("stops", "stops.csv",
                "stop_id,name,stop_type,source_id,is_verified\n"
                        + "demo-a,Fixture A,TEST,demo-source,false\n"
                        + "demo-b,Fixture B,TEST,demo-source,false\n");
        MockMultipartFile routes = csv("routes", "routes.csv",
                "route_id,route_name,transport_mode,direction,source_id,is_verified\n"
                        + "demo-route,Fixture route,TEST,outbound,demo-source,false\n");
        MockMultipartFile routeStops = csv("routeStops", "route_stops.csv",
                "route_id,stop_id,sequence_number\n"
                        + "demo-route,demo-a,0\n"
                        + "demo-route,demo-b,1\n");
        MockMultipartFile fares = csv("fareRules", "fare_rules.csv",
                "fare_rule_id,transport_mode,route_id,calculation_method,parameters,source_id,effective_from,is_verified\n"
                        + "demo-fare,TEST,demo-route,documented-test-rule,test-only parameters,demo-source,2026-01-01T00:00:00Z,false\n");

        mockMvc.perform(multipart("/api/v1/admin/import/csv")
                        .file(source).file(stops).file(routes).file(routeStops).file(fares)
                        .header("X-Import-Token", "test-import-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status", is("imported")))
                .andExpect(jsonPath("$.dataSourcesImported", is(1)))
                .andExpect(jsonPath("$.stopsImported", is(2)))
                .andExpect(jsonPath("$.routesImported", is(1)))
                .andExpect(jsonPath("$.routeStopsImported", is(2)))
                .andExpect(jsonPath("$.fareRulesImported", is(1)));

        mockMvc.perform(multipart("/api/v1/admin/import/csv").file(source))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/stops").param("q", "Fixture A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void rejectsInvalidJsonImportWithoutWritingRecords() throws Exception {
        String invalidImport = """
                {
                  "dataSources": [{
                    "sourceId": "demo-source",
                    "sourceName": "Fixture source",
                    "sourceType": "DEMONSTRATION",
                    "sourceReference": "test-fixture",
                    "license": "test-only"
                  }],
                  "stops": [{
                    "stopId": "bad-stop",
                    "name": "Fixture stop",
                    "stopType": "TEST",
                    "latitude": 95.0,
                    "longitude": 20.0,
                    "isVerified": true,
                    "sourceId": "demo-source"
                  }],
                  "routes": [],
                  "routeStops": [],
                  "fareRules": []
                }
                """;
        mockMvc.perform(post("/api/v1/admin/import/json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Import-Token", "test-import-token")
                        .content(invalidImport))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details", hasSize(2)));
        org.junit.jupiter.api.Assertions.assertEquals(
                0,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM data_sources WHERE source_id = 'demo-source'", Integer.class)
        );
    }

    @Test
    void reportsDuplicateIdsMissingReferencesInvalidSequencesAndInvalidFares() throws Exception {
        String invalidImport = """
                {
                  "dataSources": [{
                    "sourceId": "demo-source",
                    "sourceName": "Fixture source",
                    "sourceType": "DEMONSTRATION",
                    "sourceReference": "test-fixture",
                    "license": "test-only"
                  }],
                  "stops": [
                    {"stopId":"duplicate-stop","name":"One","stopType":"TEST","sourceId":"demo-source"},
                    {"stopId":"duplicate-stop","name":"Two","stopType":"TEST","sourceId":"demo-source"},
                    {"stopId":"bad-coordinates","name":"Three","stopType":"TEST","sourceId":"missing-source","latitude":-91,"longitude":181}
                  ],
                  "routes": [
                    {"routeId":"duplicate-route","routeName":"One","transportMode":"TEST","direction":"out","sourceId":"demo-source"},
                    {"routeId":"duplicate-route","routeName":"Two","transportMode":"TEST","direction":"out","sourceId":"demo-source"}
                  ],
                  "routeStops": [
                    {"routeId":"duplicate-route","stopId":"missing-stop","sequenceNumber":0},
                    {"routeId":"duplicate-route","stopId":"missing-stop","sequenceNumber":2},
                    {"routeId":"duplicate-route","stopId":"missing-stop","sequenceNumber":2}
                  ],
                  "fareRules": [{
                    "fareRuleId":"bad-fare",
                    "transportMode":"TEST",
                    "routeId":"missing-route",
                    "calculationMethod":"fixed",
                    "baseFareMinor":-1,
                    "currencyCode":"xx",
                    "sourceId":"missing-source",
                    "isVerified":false
                  }, {
                    "fareRuleId":"missing-fare-information",
                    "transportMode":"TEST",
                    "calculationMethod":"unknown",
                    "sourceId":"demo-source",
                    "effectiveFrom":"2026-01-01T00:00:00Z",
                    "isVerified":false
                  }]
                }
                """;
        mockMvc.perform(post("/api/v1/admin/import/json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Import-Token", "test-import-token")
                        .content(invalidImport))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[*].field", hasItems(
                        "stops.stopId",
                        "stops[2].sourceId",
                        "stops[2].latitude",
                        "stops[2].longitude",
                        "routes.routeId",
                        "routeStops[0].stopId",
                        "routeStops[duplicate-route]",
                        "fareRules[0].routeId",
                        "fareRules[0].sourceId",
                        "fareRules[0].effectiveFrom",
                        "fareRules[0].baseFareMinor",
                        "fareRules[0].currencyCode",
                        "fareRules[1].fareInformation"
                )));
        org.junit.jupiter.api.Assertions.assertEquals(
                0,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM data_sources WHERE source_id = 'demo-source'", Integer.class)
        );
    }

    @Test
    void importsJsonWhenAuthorized() throws Exception {
        mockMvc.perform(post("/api/v1/admin/import/json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Import-Token", "test-import-token")
                        .content("""
                                {
                                  "dataSources": [{
                                    "sourceId": "json-source",
                                    "sourceName": "Test fixture",
                                    "sourceType": "DEMONSTRATION",
                                    "sourceReference": "test-only",
                                    "license": "test-only"
                                  }]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dataSourcesImported", is(1)))
                .andExpect(jsonPath("$.stopsImported", is(0)));
    }

    private static MockMultipartFile csv(String name, String filename, String contents) {
        return new MockMultipartFile(name, filename, "text/csv", contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
