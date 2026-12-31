-- Phase 8.4: rider safety.

ALTER TABLE rides ADD COLUMN same_gender_only BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE colleges ADD COLUMN safety_contact_email VARCHAR(255);

CREATE TABLE trusted_contacts (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    name    VARCHAR(100) NOT NULL,
    phone   VARCHAR(20) NOT NULL
);

CREATE TABLE trip_links (
    token      VARCHAR(64) PRIMARY KEY,
    ride_id    UUID NOT NULL REFERENCES rides(ride_id) ON DELETE CASCADE,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (ride_id, created_by)
);

CREATE INDEX idx_trip_links_created_by ON trip_links (created_by);

CREATE TABLE sos_events (
    sos_id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    college_id         UUID NOT NULL REFERENCES colleges(college_id),
    ride_id            UUID NOT NULL REFERENCES rides(ride_id) ON DELETE CASCADE,
    raised_by          UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    driver_lat         DOUBLE PRECISION,
    driver_lng         DOUBLE PRECISION,
    driver_location_at TIMESTAMPTZ,
    raiser_lat         DOUBLE PRECISION,
    raiser_lng         DOUBLE PRECISION,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_sos_events_college ON sos_events (college_id, created_at);
CREATE INDEX idx_sos_events_raised_by ON sos_events (raised_by);

-- Keep Supabase's REST API out: only the backend reads or writes these.
ALTER TABLE trusted_contacts ENABLE ROW LEVEL SECURITY;
ALTER TABLE trip_links ENABLE ROW LEVEL SECURITY;
ALTER TABLE sos_events ENABLE ROW LEVEL SECURITY;
