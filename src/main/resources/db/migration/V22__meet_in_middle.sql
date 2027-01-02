-- How far out of their way the driver will go, and how long the ride took before anyone's stop was added.
ALTER TABLE rides
    ADD COLUMN max_detour_minutes SMALLINT NOT NULL DEFAULT 10 CHECK (max_detour_minutes IN (0, 5, 10)),
    ADD COLUMN base_duration_seconds INTEGER;

UPDATE rides SET base_duration_seconds = estimated_duration_seconds;

-- What this rider's stop added to the ride when they asked.
ALTER TABLE bookings
    ADD COLUMN added_seconds INTEGER,
    -- The rider's stretch when the driver accepted, so a later rider's stop does not lengthen it.
    ADD COLUMN agreed_meters INTEGER;
