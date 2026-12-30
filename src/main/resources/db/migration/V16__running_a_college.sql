-- Phase 9.4: licence end date and per-college settings. NULL settings mean the deployment's default.

ALTER TABLE colleges ADD COLUMN licence_ends_on DATE;
ALTER TABLE colleges ADD COLUMN campus_radius_meters DOUBLE PRECISION;
ALTER TABLE colleges ADD COLUMN fare_cost_per_km NUMERIC(6, 2);
ALTER TABLE colleges ADD COLUMN staff_allowed BOOLEAN NOT NULL DEFAULT true;

ALTER TABLE users ADD COLUMN staff BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE college_gates (
    college_id UUID NOT NULL REFERENCES colleges(college_id) ON DELETE CASCADE,
    name       VARCHAR(100) NOT NULL,
    lat        DOUBLE PRECISION NOT NULL,
    lng        DOUBLE PRECISION NOT NULL
);

CREATE INDEX idx_college_gates_college ON college_gates (college_id);

CREATE TABLE college_staff_domains (
    email_domain VARCHAR(255) PRIMARY KEY CHECK (email_domain = lower(email_domain)),
    college_id   UUID NOT NULL REFERENCES colleges(college_id) ON DELETE CASCADE
);

CREATE INDEX idx_college_staff_domains_college ON college_staff_domains (college_id);

-- Keep Supabase's REST API out: only the backend reads or writes these.
ALTER TABLE college_gates ENABLE ROW LEVEL SECURITY;
ALTER TABLE college_staff_domains ENABLE ROW LEVEL SECURITY;
