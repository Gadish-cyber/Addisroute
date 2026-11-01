package com.addisroute.api.data;

import com.addisroute.api.search.JourneyResult;
import com.addisroute.api.search.RouteSearchEngine;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Validated
@RestController
@RequestMapping("/api/v1")
public class TransitController {
    private final TransitDataRepository repository;
    private final RouteSearchEngine routeSearchEngine;

    public TransitController(TransitDataRepository repository, RouteSearchEngine routeSearchEngine) {
        this.repository = repository;
        this.routeSearchEngine = routeSearchEngine;
    }

    @GetMapping("/stops")
    public List<StopSearchResult> searchStops(
            @RequestParam @NotBlank @Size(max = 100) String q,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit
    ) {
        return repository.searchVerifiedStops(q, limit);
    }

    @GetMapping("/stops/nearby")
    public List<NearbyStopSummary> findNearbyStops(
            @RequestParam @DecimalMin("-90.0") @DecimalMax("90.0") double latitude,
            @RequestParam @DecimalMin("-180.0") @DecimalMax("180.0") double longitude,
            @RequestParam(defaultValue = "3000") @Min(100) @Max(10000) int radiusMeters,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int limit
    ) {
        return repository.findNearbyVerifiedStops(latitude, longitude, radiusMeters, limit);
    }

    @PostMapping("/stops/details")
    public List<StopSummary> getStopsByIds(@Valid @RequestBody StopDetailsRequest request) {
        return repository.findVerifiedStopsByIds(request.stopIds());
    }

    @GetMapping("/stops/{stopId}")
    public StopDetails getStop(@PathVariable @NotBlank @Size(max = 120) String stopId) {
        return repository.findVerifiedStopById(stopId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Verified stop not found"));
    }

    @GetMapping("/routes/{routeId}")
    public RouteDetails getRoute(@PathVariable @NotBlank @Size(max = 120) String routeId) {
        return repository.findVerifiedRouteById(routeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Verified route not found"));
    }

    @GetMapping("/routes/{routeId}/stops")
    public List<StopDetails> getRouteStops(@PathVariable @NotBlank @Size(max = 120) String routeId) {
        return getRoute(routeId).stops();
    }

    @GetMapping("/journeys")
    public JourneySearchResponse findJourney(
            @RequestParam @NotBlank @Size(max = 120) String originStopId,
            @RequestParam @NotBlank @Size(max = 120) String destinationStopId
    ) {
        if (!repository.isVerifiedStop(originStopId) || !repository.isVerifiedStop(destinationStopId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Verified origin or destination stop not found");
        }
        List<JourneyResult> results = routeSearchEngine.findJourneys(
                originStopId, destinationStopId, repository.findVerifiedRoutes(), 2, 5);
        return new JourneySearchResponse(
                originStopId, destinationStopId, !results.isEmpty(),
                results.isEmpty() ? null : results.get(0), results);
    }
}
