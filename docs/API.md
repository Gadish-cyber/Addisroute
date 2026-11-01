# AddisRoute API contract

The backend uses JDBC against PostgreSQL. It does not expose database credentials to Android.
Normal API endpoints return only verified stops/routes. No endpoint invents fare, distance, or
travel-time estimates.

## Base URL

| Caller | Development base URL |
|---|---|
| Browser/PowerShell on the backend PC | `http://localhost:8080` |
| Android emulator on that same PC | `http://10.0.2.2:8080` |
| Physical Android device | `http://<backend-PC-LAN-IP>:8080` (both devices must be on a reachable network) |

Use HTTPS and an appropriately hosted API outside local development. Debug builds allow cleartext
for local development; release builds allow it only to the emulator host alias.

The Android development client defaults to `http://10.0.2.2:8080` (the Android emulator's
host-machine alias). On a physical device, open **Settings → Backend address**, enter the
backend computer's reachable LAN IPv4 address (for example `http://192.168.1.10:8080`), and tap
**Test & save**. The phone and computer must be on a network that permits device-to-device
connections, and the computer firewall must allow inbound TCP port 8080. The debug-only cleartext
policy is not for production deployments.

All paths below are relative to the base URL. Responses use JSON and UTF-8. Query values and path
IDs must be URL encoded.

### Health check

`GET /health` checks the database connection and returns `{"status":"ok","database":"connected"}`
when the API and PostgreSQL are reachable.

## Public read endpoints

### Search stops

`GET /api/v1/stops?q={text}&limit={count}`

`q` is required (1–100 characters); `limit` is optional, defaults to 20, and must be 1–50. Matches
include stop name, English/Amharic names, and area name (case-insensitive substring). Only verified
stops are returned.

```json
[
  {
    "stopId": "stable-id",
    "name": "Display name",
    "nameEn": "English name",
    "nameAm": null,
    "areaName": "Area",
    "routeLabels": ["AB118", "AB130"]
  }
]
```

`routeLabels` lists verified routes serving the stop, using route codes when available and route
names otherwise. Use these labels to distinguish suggestions that share a stop name.

An empty result is `200 OK` with `[]`.

### Find nearby stops

`GET /api/v1/stops/nearby?latitude={lat}&longitude={lon}&radiusMeters={meters}&limit={count}`

Latitude and longitude are required and must be within their geographic ranges. Radius defaults to
3,000 meters and is limited to 100–10,000 meters; limit defaults to 20 and is limited to 1–50.
Results include only verified stops with coordinates, sorted by actual distance and filtered to the
requested radius. An empty result is `200 OK` with `[]`.

### Get several stops

`POST /api/v1/stops/details`

Accepts `{"stopIds":["first-stop","second-stop"]}` with 1–150 IDs and returns matching verified
stop summaries. This supports showing ordered, named stops in journey legs without putting IDs in
URL paths.

### Get a stop

`GET /api/v1/stops/{stopId}`

```json
{
  "stopId": "stable-id",
  "name": "Display name",
  "nameEn": "English name",
  "nameAm": null,
  "latitude": null,
  "longitude": null,
  "stopType": "bus_stop",
  "areaName": "Area",
  "sourceId": "source-id"
}
```

Unknown or unverified stop IDs return `404 Not Found`.

### Get a directed route

`GET /api/v1/routes/{routeId}`

```json
{
  "routeId": "stable-route-id",
  "routeName": "Route display name",
  "routeCode": null,
  "transportMode": "bus",
  "direction": "outbound",
  "description": null,
  "sourceId": "source-id",
  "stops": [
    {
      "stopId": "first-stop",
      "name": "First stop",
      "nameEn": null,
      "nameAm": null,
      "latitude": null,
      "longitude": null,
      "stopType": "bus_stop",
      "areaName": null,
      "sourceId": "source-id"
    }
  ]
}
```

The `stops` list is in ascending `sequence_number` order. Reverse travel requires a separately
verified directed route. Unknown, unverified, or incomplete routes return `404 Not Found`.

### Get route stops

`GET /api/v1/routes/{routeId}/stops`

Returns the same ordered stop objects as the route response's `stops` array. Unknown, unverified,
or incomplete routes return `404 Not Found`.

### Find a journey

`GET /api/v1/journeys?originStopId={id}&destinationStopId={id}`

Both IDs are required and must identify verified stops. The search uses directed verified routes
and allows up to two transfers. It returns up to five distinct route sequences, ranked by fewer
transfers and then fewer stop-to-stop legs. The legacy `journey` field remains the first result;
`journeys` contains the complete ranked options. The API does not calculate fares, schedules, or
travel times.

```json
{
  "originStopId": "first-stop",
  "destinationStopId": "last-stop",
  "found": true,
  "journey": {
    "transferCount": 1,
    "stopCount": 3,
    "legs": [
      {
        "routeId": "route-one",
        "routeName": "Route one",
        "routeCode": null,
        "fromStopId": "first-stop",
        "toStopId": "transfer-stop",
        "stopIds": ["first-stop", "transfer-stop"]
      },
      {
        "routeId": "route-two",
        "routeName": "Route two",
        "routeCode": null,
        "fromStopId": "transfer-stop",
        "toStopId": "last-stop",
        "stopIds": ["transfer-stop", "last-stop"]
      }
    ]
  },
  "journeys": [
    {
      "transferCount": 1,
      "stopCount": 3,
      "legs": [
        {
          "routeId": "route-one",
          "routeName": "Route one",
          "routeCode": null,
          "fromStopId": "first-stop",
          "toStopId": "transfer-stop",
          "stopIds": ["first-stop", "transfer-stop"]
        },
        {
          "routeId": "route-two",
          "routeName": "Route two",
          "routeCode": null,
          "fromStopId": "transfer-stop",
          "toStopId": "last-stop",
          "stopIds": ["transfer-stop", "last-stop"]
        }
      ]
    }
  ]
}
```

If the stops are known but no route is available, the response is `200 OK` with `"found": false` and
`"journey": null` and an empty `"journeys"` array. Unknown/unverified stop IDs return `404 Not Found`.

## Error format

Errors use this JSON shape:

```json
{
  "timestamp": "2026-10-30T06:00:00Z",
  "status": 404,
  "error": "Not Found",
  "message": "Verified stop not found",
  "details": []
}
```

Common statuses: `201 Created` for successful imports; `400 Bad Request` for invalid/missing parameters or invalid imports; `401
Unauthorized` for an invalid import token; `404 Not Found` for unknown/unverified IDs; `409 Conflict`
for a concurrent duplicate database key; `503 Service Unavailable` when protected imports are not
configured. Validation errors include field-level entries in `details`.

## Import-only endpoints

`POST /api/v1/admin/import/json` accepts `TransitImportRequest` JSON.
`POST /api/v1/admin/import/csv` accepts multipart parts named `dataSources`, `stops`, `routes`,
`routeStops`, and `fareRules`. Both require the `X-Import-Token` header and are documented with
field requirements, templates, validation rules, and response examples in
[`IMPORTING_DATA.md`](IMPORTING_DATA.md). Do not put that token in the Android app.
