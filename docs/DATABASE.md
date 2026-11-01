# Database and route-search API

## Status

The local Room schema is implemented in `AppDatabase` (schema version 1) and exported to
`app/schemas/com.example.addisroute.data.local.AppDatabase/1.json`. The app does not open the
database yet, and no transport records are bundled. This is intentional: there is no verified
Addis Ababa dataset to seed. Search should remain unavailable rather than return invented data.

The `backend` Gradle module provides a Spring Boot API backed by PostgreSQL using `JdbcTemplate`;
there are no JPA entities or ORM repositories in the backend. Flyway applies the initial schema on
startup. PostgreSQL credentials are supplied only to the backend using
`ADDISROUTE_DB_URL`, `ADDISROUTE_DB_USERNAME`, and `ADDISROUTE_DB_PASSWORD`; never put them in the
Android app or source control. The local URL defaults to `jdbc:postgresql://localhost:5432/Addisroute`.
The backend exposes the read endpoints documented in [`API.md`](API.md), plus protected JSON and
CSV import endpoints documented in [`IMPORTING_DATA.md`](IMPORTING_DATA.md). Only verified stops
and routes are searchable. Journey search preserves route direction and ranks by fewest transfers,
then fewest stops; it currently searches up to two transfers and does not estimate fares or travel
times.

From pgAdmin, open the `Addisroute` database and check **Schemas → public → Tables**. If it is
empty, the backend migration creates the schema when the backend starts. The schema contains no
transport records; records must come from a verified dataset with documented provenance and
license. Do not mark records verified until their source and direction have been checked.

For local development, set the three `ADDISROUTE_DB_*` environment variables in the terminal used
to launch the backend. Then run `.\gradlew.bat :backend:bootRun` from the project root. With the
current empty database, stop search returns no stops and journey search returns `found: false`.

Room runtime and its Java annotation processor use version 2.7.2. Keep the exported schema under
version control and add an explicit migration whenever the database version changes. Do not use
destructive migrations for released user data.

## PostgreSQL schema (Flyway V1)

The existing migration is `backend/src/main/resources/db/migration/V1__create_transit_schema.sql`.
It was applied to the developer database; it has not been edited or replaced. The importer and read
endpoints use these same tables. There is no backend migration V2.

| PostgreSQL table | Columns and constraints | Relationships / indexes |
|---|---|---|
| `data_sources` | `source_id VARCHAR(120)` PK; required `source_name VARCHAR(255)`, `source_type VARCHAR(80)`; optional `source_reference TEXT`, `license TEXT`, `retrieved_at TIMESTAMPTZ`, `last_verified_at TIMESTAMPTZ`, `notes TEXT` | Provenance referenced by stops, routes and fares |
| `stops` | `stop_id VARCHAR(120)` PK; required `name VARCHAR(255)`, `stop_type VARCHAR(80)`, `source_id VARCHAR(120)`; optional `name_en/name_am VARCHAR(255)`, `latitude/longitude DOUBLE PRECISION`, `area_name VARCHAR(255)`, `last_verified_at/updated_at TIMESTAMPTZ`; `is_verified BOOLEAN` defaults false; coordinates constrained to latitude -90..90 and longitude -180..180 | `source_id` FK to `data_sources`; indexes on names, area, source |
| `transport_routes` | `route_id VARCHAR(120)` PK; required `route_name VARCHAR(255)`, `transport_mode VARCHAR(80)`, `direction VARCHAR(120)`, `source_id VARCHAR(120)`; optional `route_code VARCHAR(120)`, `description TEXT`, `updated_at TIMESTAMPTZ`; `is_verified BOOLEAN` defaults false | `source_id` FK to `data_sources`; indexes on code, mode, source |
| `route_stops` | `route_id/stop_id VARCHAR(120)` required; `sequence_number INTEGER` required and non-negative; PK `(route_id, sequence_number)` | `route_id` FK cascades on route deletion; `stop_id` FK to stops; indexes on stop and `(route_id, stop_id)` |
| `fare_rules` | `fare_rule_id VARCHAR(120)` PK; required `transport_mode VARCHAR(80)`, `calculation_method VARCHAR(120)`, `source_id VARCHAR(120)`, `effective_from TIMESTAMPTZ`; optional `route_id VARCHAR(120)`, `base_fare_minor BIGINT`, `currency_code VARCHAR(3)`, `parameters TEXT`, `effective_until/updated_at TIMESTAMPTZ`; `is_verified BOOLEAN` defaults false; non-negative amount and increasing validity interval constraints | Optional `route_id` FK to routes, `source_id` FK to data sources; indexes on mode, route and source |

`source_reference` and `license` are nullable in the original SQL schema to preserve its existing
shape; the import API requires both before importing a provenance record. Fare columns allow
unverified/incomplete records at the SQL level, while import validation requires meaningful fare
information and provenance. Backend routes are directed records; sequence order is never reversed.

## Local Room schema

The Android `AppDatabase` (version 1) is exported to
`app/schemas/com.example.addisroute.data.local.AppDatabase/1.json`. Local-only user data stays on
the device; it is not part of PostgreSQL:

| Table | Purpose | Important relationships |
|---|---|---|
| `data_sources` | Provenance, license, retrieval and verification metadata | Referenced by stops, routes and fare rules |
| `stops` | Stable stop identifiers, display/alternate names, optional coordinates and verification status | `sourceId` references `data_sources` |
| `transport_routes` | Route names/codes, mode and explicit direction | `sourceId` references `data_sources` |
| `route_stops` | Stop order for a specific directed route | Composite primary key `(routeId, sequenceNumber)`; references route and stop |
| `fare_rules` | Source-backed rules with validity interval and mode/optional route scope | References source and optional route |
| `saved_routes` | Locally saved origin/destination identifiers and display name | References both stop identifiers; stop deletion is restricted |
| `recent_searches` | Local search history using stable stop identifiers | References both stop identifiers |

The Room entities and DAOs are under `app/src/main/java/com/example/addisroute/data/local`. Room
entities represent the shared transit records plus local `saved_routes` and `recent_searches`.
`SavedRouteDao` supports local CRUD/listing; `RecentSearchDao` provides bounded search history;
the other DAOs provide stop, route, route-stop, fare, and provenance access. The current Android UI
does not yet call the API or initialize/use Room.

The Room columns are: `data_sources(sourceId, sourceName, sourceType, sourceReference, license,
retrievedAt, lastVerifiedAt, notes)`; `stops(stopId, name, nameEn, nameAm, latitude, longitude,
stopType, areaName, isVerified, sourceId, lastVerifiedAt, updatedAt)`; `transport_routes(routeId,
routeName, routeCode, transportMode, direction, description, isVerified, sourceId, updatedAt)`;
`route_stops(routeId, stopId, sequenceNumber)`; `fare_rules(fareRuleId, transportMode, routeId,
calculationMethod, baseFareMinor, currencyCode, parameters, sourceId, effectiveFrom, effectiveUntil,
isVerified, updatedAt)`; `saved_routes(savedRouteId, displayName, originStopId, destinationStopId,
preferredRouteId, createdAt, updatedAt)`; and `recent_searches(searchId, originStopId,
destinationStopId, searchedAt)`. Room timestamps are Unix milliseconds, whereas PostgreSQL stores
timestamps with time zone; API serialization uses ISO-8601 timestamps.

## Backend implementation audit

`TransitDataRepository` is the JDBC read repository; `TransitImportService` validates and
transactionally inserts imports; `RouteSearchEngine` is the directed graph search service.
`TransitController` exposes public read routes and `TransitImportController` exposes token-protected
CSV/JSON imports. `ApiExceptionHandler` formats request, validation, authorization, not-found, and
database-conflict responses. No Hibernate/JPA model or additional backend migration exists.
Endpoint paths, methods, parameters, and JSON examples are maintained in [`API.md`](API.md).

Coordinates and fare amounts are nullable. No fare calculation is implied by storing a fare rule;
the rule must be verified, current, and supported by the fare evaluator before it can be shown.
`baseFareMinor` stores a minor currency unit (for example, cents); `effectiveFrom`, `effectiveUntil`,
and the `*At` timestamps are Unix epoch milliseconds. `parameters` is reserved for a documented,
validated rule-specific representation; it must not be used to bypass source or verification checks.

## DAOs and constraints

DAOs are under `data/local/dao`. Stop lookup searches primary, English, Amharic and area names.
Route-stop order is explicit and is not reversed automatically. Foreign keys preserve provenance
and prevent deletion of stops still referenced by saved/recent journeys. Route-stop rows cascade
when their route is deleted.

Recent-search retention is exposed through `RecentSearchDao.pruneToLimit(limit)`. Callers should
insert a search and prune history in one Room transaction, validate a positive limit, and execute
all DAO operations off the main thread.

## Import and provenance

The backend accepts CSV or JSON imports and validates duplicate IDs, foreign-key references,
coordinates, route order, data source/license metadata and fare details before transactionally
inserting. Imports do not overwrite existing IDs. See [`IMPORTING_DATA.md`](IMPORTING_DATA.md) for
field requirements, token configuration, templates, validation and response examples. No actual
transport dataset is included. CSV templates are headers only and contain no fictional Addis
Ababa data.

## Migrations

Version 1 is the initial schema. Before shipping a later schema version:

1. Increment `@Database(version = ...)`.
2. Add and test an explicit `Migration(oldVersion, newVersion)`.
3. Keep the generated versioned JSON schema.
4. Verify saved routes and recent searches survive the migration.

No database migration beyond existing V1 was required for these API/import features, so the existing
migration was preserved. The backend integration tests run against an isolated H2 schema mirroring
V1; they do not apply test writes to PostgreSQL.
