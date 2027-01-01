-- The photo itself is in Supabase storage; this is its file name there.
ALTER TABLE users ADD COLUMN photo_path TEXT;
