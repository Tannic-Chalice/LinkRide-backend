-- Phase 8.3: terms acceptance, account deletion, sign-out, and restrictions that outlive an account.

ALTER TABLE users ADD COLUMN terms_version VARCHAR(20);
ALTER TABLE users ADD COLUMN terms_accepted_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN signed_out_before TIMESTAMPTZ;

CREATE TABLE restriction_holds (
    hold_id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    college_id      UUID NOT NULL REFERENCES colleges(college_id),
    email_hash      CHAR(64) NOT NULL,
    phone_hash      CHAR(64) NOT NULL,
    blocked         BOOLEAN NOT NULL,
    suspended_until TIMESTAMPTZ
);

CREATE INDEX idx_restriction_holds_college ON restriction_holds (college_id);

-- Keep Supabase's REST API out: only the backend reads or writes this.
ALTER TABLE restriction_holds ENABLE ROW LEVEL SECURITY;
