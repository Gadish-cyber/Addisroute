package com.addisroute.api.importdata;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/admin/import")
public class TransitImportController {
    private final TransitImportService importService;
    private final TransitCsvReader csvReader;
    private final String importToken;

    public TransitImportController(
            TransitImportService importService,
            TransitCsvReader csvReader,
            @Value("${addisroute.import.api-token:}") String importToken
    ) {
        this.importService = importService;
        this.csvReader = csvReader;
        this.importToken = importToken;
    }

    @PostMapping("/json")
    @ResponseStatus(HttpStatus.CREATED)
    public ImportSummary importJson(@RequestBody TransitImportRequest request, HttpServletRequest httpRequest) {
        authorize(httpRequest);
        return importService.importData(request);
    }

    @PostMapping(value = "/csv", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public ImportSummary importCsv(
            @RequestPart(value = "dataSources", required = false) MultipartFile dataSources,
            @RequestPart(value = "stops", required = false) MultipartFile stops,
            @RequestPart(value = "routes", required = false) MultipartFile routes,
            @RequestPart(value = "routeStops", required = false) MultipartFile routeStops,
            @RequestPart(value = "fareRules", required = false) MultipartFile fareRules,
            HttpServletRequest httpRequest
    ) {
        authorize(httpRequest);
        if (isEmpty(dataSources) && isEmpty(stops) && isEmpty(routes)
                && isEmpty(routeStops) && isEmpty(fareRules)) {
            throw new ImportValidationException(java.util.List.of(
                    new ImportIssue("files", "provide at least one non-empty CSV file")));
        }
        return importService.importData(csvReader.read(dataSources, stops, routes, routeStops, fareRules));
    }

    private void authorize(HttpServletRequest request) {
        if (importToken.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Import endpoint is disabled until an import token is configured");
        }
        String provided = request.getHeader("X-Import-Token");
        if (provided == null || !MessageDigest.isEqual(
                importToken.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "A valid X-Import-Token is required");
        }
    }

    private static boolean isEmpty(MultipartFile file) {
        return file == null || file.isEmpty();
    }
}
