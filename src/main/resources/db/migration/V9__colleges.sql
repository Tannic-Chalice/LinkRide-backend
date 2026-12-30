-- Phase 8.1: the college is the only group. It replaces the group tables from V8.

DROP TABLE group_members;
DROP TABLE community_groups;

CREATE TABLE colleges (
    college_id   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name         VARCHAR(150) NOT NULL,
    email_domain VARCHAR(255) NOT NULL UNIQUE CHECK (email_domain = lower(email_domain)),
    campus_lat   DOUBLE PRECISION NOT NULL,
    campus_lng   DOUBLE PRECISION NOT NULL
);

INSERT INTO colleges (name, email_domain, campus_lat, campus_lng)
VALUES ('RV College of Engineering', 'rvce.edu.in', 12.9232, 77.50065);

-- Accounts from before this have no college unless their address already matches.
ALTER TABLE users ADD COLUMN college_id UUID REFERENCES colleges(college_id);

UPDATE users
SET college_id = (SELECT college_id FROM colleges WHERE email_domain = 'rvce.edu.in')
WHERE lower(college_email) LIKE '%@rvce.edu.in';
