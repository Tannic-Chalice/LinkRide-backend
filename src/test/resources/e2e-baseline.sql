-- The users and vehicles tables predate Flyway on the real database (baselined as version 1),
-- so a throwaway test database has to create them before V2 onwards can run.
CREATE TABLE users (
    id             UUID PRIMARY KEY,
    full_name      TEXT NOT NULL,
    college_email  TEXT NOT NULL UNIQUE,
    phone_number   TEXT NOT NULL UNIQUE,
    gender         TEXT,
    rating         NUMERIC,
    is_verified    BOOLEAN,
    created_at     TIMESTAMPTZ,
    updated_at     TIMESTAMPTZ
);

-- is_active is added by V2.
CREATE TABLE vehicles (
    car_id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id      UUID NOT NULL REFERENCES users(id),
    number_plate  TEXT NOT NULL UNIQUE,
    car_make      TEXT NOT NULL,
    car_model     TEXT NOT NULL,
    colour        TEXT,
    no_of_seats   INT NOT NULL,
    has_ac        BOOLEAN,
    is_verified   BOOLEAN,
    created_at    TIMESTAMPTZ
);

-- Also predate Flyway. Hibernate validates every entity at startup, so they must exist.
CREATE TABLE favorites (
    favorite_id    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID NOT NULL REFERENCES users(id),
    label          VARCHAR(60) NOT NULL,
    type           VARCHAR(20) NOT NULL,
    address        TEXT NOT NULL,
    latitude       DOUBLE PRECISION NOT NULL,
    longitude      DOUBLE PRECISION NOT NULL,
    icon           VARCHAR(20) NOT NULL,
    is_pinned      BOOLEAN NOT NULL,
    display_order  INT NOT NULL,
    created_at     TIMESTAMPTZ,
    updated_at     TIMESTAMPTZ
);

CREATE TABLE trip_history (
    trip_id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    driver_id            UUID NOT NULL REFERENCES users(id),
    rider_id             UUID NOT NULL REFERENCES users(id),
    final_cost           NUMERIC NOT NULL,
    pickup_address       TEXT,
    destination_address  TEXT,
    completed_at         TIMESTAMPTZ
);

CREATE TABLE wallet_transactions (
    transaction_id    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID NOT NULL REFERENCES users(id),
    trip_id           TEXT,
    amount            NUMERIC NOT NULL,
    transaction_type  TEXT,
    status            TEXT,
    created_at        TIMESTAMPTZ
);
