-- Everything the redesigned app needs on top of V7. Additive only: new tables, and new columns
-- that are nullable or have a default, so existing rows stay valid.

-- Accounts: college staff, and accounts their college has paused.
ALTER TABLE users ADD COLUMN role TEXT NOT NULL DEFAULT 'STUDENT'
    CONSTRAINT chk_users_role CHECK (role IN ('STUDENT', 'ADMIN'));
-- Paused until this moment. A block has no end date.
ALTER TABLE users ADD COLUMN suspended_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN blocked BOOLEAN NOT NULL DEFAULT false;

-- Vehicle approval. is_verified stays the source of truth for "approved"; an unverified vehicle
-- with a reason was rejected, and one without a reason is still waiting.
ALTER TABLE vehicles ADD COLUMN rejection_reason TEXT;
ALTER TABLE vehicles ADD COLUMN reviewed_at TIMESTAMPTZ;
ALTER TABLE vehicles ADD COLUMN reviewed_by UUID REFERENCES users(id);

-- Why a booking was cancelled, and the cash or UPI payment between rider and driver. No money
-- moves through LinkRide: these only record what each side says happened.
ALTER TABLE bookings ADD COLUMN cancel_reason TEXT;
ALTER TABLE bookings ADD COLUMN rider_paid_at TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN payment_received_at TIMESTAMPTZ;

CREATE TABLE ratings (
    rating_id    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id   UUID NOT NULL REFERENCES bookings(booking_id),
    rater_id     UUID NOT NULL REFERENCES users(id),
    ratee_id     UUID NOT NULL REFERENCES users(id),
    stars        INT NOT NULL CONSTRAINT chk_ratings_stars CHECK (stars BETWEEN 1 AND 5),
    -- Comma-separated, for example "On time,Friendly".
    tags         TEXT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_ratings_booking_rater UNIQUE (booking_id, rater_id)
);
CREATE INDEX idx_ratings_ratee_id ON ratings (ratee_id);

CREATE TABLE reports (
    report_id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id       UUID NOT NULL REFERENCES users(id),
    -- Both are empty for a general message to the college admin.
    reported_user_id  UUID REFERENCES users(id),
    booking_id        UUID REFERENCES bookings(booking_id),
    reason            TEXT NOT NULL CONSTRAINT chk_reports_reason CHECK (reason IN
                          ('UNSAFE_DRIVING', 'RUDE', 'DID_NOT_SHOW_UP', 'WRONG_CAR_OR_PERSON',
                           'SOMETHING_ELSE', 'ACCOUNT_HELP')),
    details           TEXT,
    status            TEXT NOT NULL DEFAULT 'OPEN' CONSTRAINT chk_reports_status CHECK (status IN
                          ('OPEN', 'ACTIONED', 'DISMISSED')),
    resolved_at       TIMESTAMPTZ,
    resolved_by       UUID REFERENCES users(id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_reports_status ON reports (status, created_at DESC);
CREATE INDEX idx_reports_reporter ON reports (reporter_id);
CREATE INDEX idx_reports_reported ON reports (reported_user_id);
