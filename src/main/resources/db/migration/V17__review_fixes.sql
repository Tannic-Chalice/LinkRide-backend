-- Fixes from the review of phases 8.4 to 9.4.

-- When a ride was completed: SOS and trip links stay open for a while after it.
ALTER TABLE rides ADD COLUMN ended_at TIMESTAMPTZ;

-- A hold also carries what deleting and signing up again must not reset.
ALTER TABLE restriction_holds ADD COLUMN previous_user_id UUID;
ALTER TABLE restriction_holds ADD COLUMN gender VARCHAR(20);
ALTER TABLE restriction_holds ADD COLUMN removed BOOLEAN NOT NULL DEFAULT false;
