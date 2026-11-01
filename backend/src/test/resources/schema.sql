CREATE TABLE data_sources (
    source_id VARCHAR(120) PRIMARY KEY,
    source_name VARCHAR(255) NOT NULL,
    source_type VARCHAR(80) NOT NULL,
    source_reference TEXT,
    license TEXT,
    retrieved_at TIMESTAMP WITH TIME ZONE,
    last_verified_at TIMESTAMP WITH TIME ZONE,
    notes TEXT
);

CREATE TABLE stops (
    stop_id VARCHAR(120) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    name_en VARCHAR(255),
    name_am VARCHAR(255),
    latitude DOUBLE PRECISION CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180),
    stop_type VARCHAR(80) NOT NULL,
    area_name VARCHAR(255),
    is_verified BOOLEAN NOT NULL DEFAULT FALSE,
    source_id VARCHAR(120) NOT NULL REFERENCES data_sources(source_id),
    last_verified_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX stops_name_idx ON stops (name);
CREATE INDEX stops_name_en_idx ON stops (name_en);
CREATE INDEX stops_name_am_idx ON stops (name_am);
CREATE INDEX stops_area_name_idx ON stops (area_name);
CREATE INDEX stops_source_id_idx ON stops (source_id);

CREATE TABLE transport_routes (
    route_id VARCHAR(120) PRIMARY KEY,
    route_name VARCHAR(255) NOT NULL,
    route_code VARCHAR(120),
    transport_mode VARCHAR(80) NOT NULL,
    direction VARCHAR(120) NOT NULL,
    description TEXT,
    is_verified BOOLEAN NOT NULL DEFAULT FALSE,
    source_id VARCHAR(120) NOT NULL REFERENCES data_sources(source_id),
    updated_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX transport_routes_code_idx ON transport_routes (route_code);
CREATE INDEX transport_routes_mode_idx ON transport_routes (transport_mode);
CREATE INDEX transport_routes_source_id_idx ON transport_routes (source_id);

CREATE TABLE route_stops (
    route_id VARCHAR(120) NOT NULL REFERENCES transport_routes(route_id) ON DELETE CASCADE,
    stop_id VARCHAR(120) NOT NULL REFERENCES stops(stop_id),
    sequence_number INTEGER NOT NULL CHECK (sequence_number >= 0),
    PRIMARY KEY (route_id, sequence_number)
);
CREATE INDEX route_stops_stop_id_idx ON route_stops (stop_id);
CREATE INDEX route_stops_route_stop_idx ON route_stops (route_id, stop_id);

CREATE TABLE fare_rules (
    fare_rule_id VARCHAR(120) PRIMARY KEY,
    transport_mode VARCHAR(80) NOT NULL,
    route_id VARCHAR(120) REFERENCES transport_routes(route_id),
    calculation_method VARCHAR(120) NOT NULL,
    base_fare_minor BIGINT CHECK (base_fare_minor IS NULL OR base_fare_minor >= 0),
    currency_code VARCHAR(3),
    parameters TEXT,
    source_id VARCHAR(120) NOT NULL REFERENCES data_sources(source_id),
    effective_from TIMESTAMP WITH TIME ZONE NOT NULL,
    effective_until TIMESTAMP WITH TIME ZONE,
    is_verified BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP WITH TIME ZONE,
    CHECK (effective_until IS NULL OR effective_until > effective_from)
);
CREATE INDEX fare_rules_mode_idx ON fare_rules (transport_mode);
CREATE INDEX fare_rules_route_id_idx ON fare_rules (route_id);
CREATE INDEX fare_rules_source_id_idx ON fare_rules (source_id);
