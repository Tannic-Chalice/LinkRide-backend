-- What the mobile app needs: stars after a ride, who has paid, and messages to the college admin.

CREATE TABLE ratings (
    rating_id  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    booking_id UUID NOT NULL REFERENCES bookings(booking_id) ON DELETE CASCADE,
    rater_id   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    ratee_id   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    stars      INT NOT NULL CHECK (stars BETWEEN 1 AND 5),
    tags       VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (booking_id, rater_id)
);
CREATE INDEX idx_ratings_ratee ON ratings (ratee_id);

ALTER TABLE bookings ADD COLUMN rider_paid_at TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN payment_received_at TIMESTAMPTZ;

CREATE TABLE help_messages (
    message_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    college_id UUID NOT NULL REFERENCES colleges(college_id),
    sender_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    message    VARCHAR(2100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Supabase serves public tables over its own REST API; row security keeps that API out.
ALTER TABLE ratings ENABLE ROW LEVEL SECURITY;
ALTER TABLE help_messages ENABLE ROW LEVEL SECURITY;
