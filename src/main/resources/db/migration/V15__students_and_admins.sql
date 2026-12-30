-- Phase 9.3: removing students, several admins with owners, and a log of admin actions.

ALTER TABLE users ADD COLUMN removed_at TIMESTAMPTZ;

-- Every admin so far was created by hand as their college's admin, so they are owners. Rows inserted
-- by hand (a college's first admin) stay owners; admins added through the API are stored as not.
ALTER TABLE college_admins ADD COLUMN is_owner BOOLEAN NOT NULL DEFAULT true;

CREATE TABLE admin_actions (
    action_id  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    college_id UUID NOT NULL REFERENCES colleges(college_id),
    admin_id   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    action     VARCHAR(40) NOT NULL,
    target_id  UUID,           -- the thing acted on: a vehicle, a report or an account
    subject_id UUID,           -- the person it affected
    detail     VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_admin_actions_college ON admin_actions (college_id, created_at DESC);

-- Keep Supabase's REST API out: only the backend reads or writes this.
ALTER TABLE admin_actions ENABLE ROW LEVEL SECURITY;
