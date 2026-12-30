-- Phase 8.5: repeat rides, holiday pauses, rider records and ride follow-ups.

-- A schedule is the ride the driver posted with a repeat_schedule; series_ride_id points at it.
CREATE TABLE schedule_occurrences (
    series_ride_id  UUID NOT NULL REFERENCES rides(ride_id) ON DELETE CASCADE,
    occurrence_date DATE NOT NULL,
    ride_id         UUID REFERENCES rides(ride_id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (series_ride_id, occurrence_date)
);

CREATE TABLE schedule_pauses (
    pause_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    series_ride_id UUID NOT NULL REFERENCES rides(ride_id) ON DELETE CASCADE,
    from_date      DATE NOT NULL,
    to_date        DATE NOT NULL CHECK (to_date >= from_date),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_schedule_pauses_series ON schedule_pauses (series_ride_id);

-- A cancellation forced by a suspension, block, report or account deletion is not held against anyone.
ALTER TABLE bookings ADD COLUMN system_cancelled BOOLEAN NOT NULL DEFAULT false;

-- One follow-up per person per booking. The message itself lives only in the recipient's notification.
CREATE TABLE ride_follow_ups (
    booking_id UUID NOT NULL REFERENCES bookings(booking_id) ON DELETE CASCADE,
    sender_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (booking_id, sender_id)
);

-- Keep Supabase's REST API out: only the backend reads or writes these.
ALTER TABLE schedule_occurrences ENABLE ROW LEVEL SECURITY;
ALTER TABLE schedule_pauses ENABLE ROW LEVEL SECURITY;
ALTER TABLE ride_follow_ups ENABLE ROW LEVEL SECURITY;

-- Schedules saved before this never did anything. Without this, cancelled and long-forgotten ones would
-- start posting rides; drivers set up a schedule again if they want one.
UPDATE rides SET repeat_schedule = NULL WHERE repeat_schedule IS NOT NULL;
