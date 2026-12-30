-- Supabase exposes public tables over its REST API. With row security on and no policies, only the
-- table owner (the backend) can read or change which colleges exist.
ALTER TABLE colleges ENABLE ROW LEVEL SECURITY;
