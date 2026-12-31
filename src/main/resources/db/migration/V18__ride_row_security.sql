-- Supabase serves public tables over its own REST API; row security keeps that API out.
-- The backend owns these tables, so it is not affected.
ALTER TABLE rides ENABLE ROW LEVEL SECURITY;
ALTER TABLE ride_waypoints ENABLE ROW LEVEL SECURITY;
