-- Phase 9.1: college admins, restrictions and reports.

CREATE TABLE college_admins (
    user_id    UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    college_id UUID NOT NULL REFERENCES colleges(college_id)
);

ALTER TABLE users ADD COLUMN suspended_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN blocked BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE vehicles ADD COLUMN rejection_reason VARCHAR(500);

CREATE TABLE reports (
    report_id   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    college_id  UUID NOT NULL REFERENCES colleges(college_id),
    reporter_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reported_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    booking_id  UUID NOT NULL REFERENCES bookings(booking_id) ON DELETE CASCADE,
    reason      VARCHAR(1000) NOT NULL,
    status      VARCHAR(10) NOT NULL CHECK (status IN ('OPEN', 'ACTIONED', 'DISMISSED')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    closed_at   TIMESTAMPTZ,
    closed_by   UUID REFERENCES users(id) ON DELETE SET NULL
);

CREATE INDEX idx_reports_reporter ON reports (reporter_id);
CREATE INDEX idx_reports_reported ON reports (reported_id);
CREATE INDEX idx_reports_college ON reports (college_id, created_at);

-- Keep Supabase's REST API out: only the backend reads or writes these.
ALTER TABLE college_admins ENABLE ROW LEVEL SECURITY;
ALTER TABLE reports ENABLE ROW LEVEL SECURITY;
