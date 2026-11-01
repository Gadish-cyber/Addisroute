# Transit data import

These are header-only CSV templates in `docs/import-templates/`; they contain no fabricated Addis
Ababa records. Import only data whose source and license/permission are documented. Use
`source_type=DEMONSTRATION` for test-only sources, keep their records unverified, and never describe
them as real transport coverage.

## Fields

All IDs are stable, unique, case-sensitive strings. Required fields must be non-empty. Empty
optional CSV cells are treated as absent. CSV timestamps use ISO-8601 UTC, for example
`2026-10-30T06:00:00Z`.

| File | Required fields | Optional fields and rules |
|---|---|---|
| `data_sources.csv` | `source_id`, `source_name`, `source_type`, `source_reference`, `license` | `retrieved_at`, `last_verified_at`, `notes`. `source_reference` should identify the real source (such as a URL or publication); `license` must state the applicable license or permission. |
| `stops.csv` | `stop_id`, `name`, `stop_type`, `source_id` | `name_en`, `name_am`, `area_name`, `latitude`, `longitude`, `is_verified`, `last_verified_at`, `updated_at`. Latitude and longitude must both be present or both absent and within WGS84 bounds. `is_verified` defaults to false. |
| `routes.csv` | `route_id`, `route_name`, `transport_mode`, `direction`, `source_id` | `route_code`, `description`, `is_verified`, `updated_at`. Each record describes one direction; reverse direction requires a separate route record. `is_verified` defaults to false. |
| `route_stops.csv` | `route_id`, `stop_id`, `sequence_number` | No optional fields. Sequence numbers are unique, contiguous, zero-based integers (`0, 1, 2, ...`) for each route. Each route in an import must have at least two route-stop records. |
| `fare_rules.csv` | `fare_rule_id`, `transport_mode`, `calculation_method`, `source_id`, `effective_from` | `route_id`, `base_fare_minor`, `currency_code`, `parameters`, `effective_until`, `is_verified`, `updated_at`. A fixed amount requires both a non-negative integer `base_fare_minor` and a three-letter uppercase `currency_code`; otherwise provide documented `parameters`. `effective_until`, when present, must be later than `effective_from`. Do not guess missing fares. |

Every stop, route, and fare must reference a source already in the database or included in the same
import. Route-stop records must reference existing or same-import stops and routes. The importer
rejects duplicate IDs, duplicate route sequence numbers, existing IDs (it never overwrites),
non-contiguous sequences, invalid coordinates, missing provenance, invalid fare fields, and marking
demonstration data verified. It validates the complete request before writing and runs inserts in a
single transaction. Validation failures return field-specific errors and write no records. A route
marked verified must have at least two ordered stops, and every referenced stop must also be
verified. Demonstration sources cannot be marked verified.

## Import API

Configure a private token in the backend process before starting it:

```powershell
$env:ADDISROUTE_IMPORT_API_TOKEN = [guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")
```

Keep the token private and do not commit it. The import endpoints are disabled when it is unset.
Send the configured value in the `X-Import-Token` header.

### JSON

`POST /api/v1/admin/import/json` with `Content-Type: application/json`. The JSON uses camelCase
field names matching the table above. Arrays may be omitted when importing only some record types.
Example shape (placeholders only; not transit records):

```json
{
  "dataSources": [],
  "stops": [],
  "routes": [],
  "routeStops": [],
  "fareRules": []
}
```

The empty arrays above illustrate field names only; include at least one real record or omit empty
arrays. Posting the empty example as-is returns a validation error.

### CSV

`POST /api/v1/admin/import/csv` as `multipart/form-data`. Attach any non-empty files using the exact
part names `dataSources`, `stops`, `routes`, `routeStops`, and `fareRules`. Use the corresponding
header-only templates. Importing a new route requires its complete ordered stop list in that import.

Successful response (`201 Created`):

```json
{
  "status": "imported",
  "dataSourcesImported": 1,
  "stopsImported": 0,
  "routesImported": 0,
  "routeStopsImported": 0,
  "fareRulesImported": 0
}
```

Validation response (`400 Bad Request`):

```json
{
  "timestamp": "2026-10-30T06:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Import validation failed",
  "details": [
    { "field": "stops[0].latitude", "message": "must be between -90 and 90" }
  ]
}
```

`401 Unauthorized` indicates a missing/incorrect token; `503 Service Unavailable` means the import
token was not configured. Existing IDs and database uniqueness conflicts are rejected; imports do
not update existing records.
