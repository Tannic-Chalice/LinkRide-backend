-- Phase 8, milestone 1: commuter groups and their members.

CREATE TABLE community_groups (
    group_id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(100) NOT NULL,
    type            VARCHAR(20)  NOT NULL CHECK (type IN ('ORGANIZATION', 'HOSTEL', 'APARTMENT', 'ROUTE')),
    email_domain    VARCHAR(255),
    anchor_name     VARCHAR(255) NOT NULL,
    anchor_lat      DOUBLE PRECISION NOT NULL,
    anchor_lng      DOUBLE PRECISION NOT NULL,
    anchor_end_name VARCHAR(255),
    anchor_end_lat  DOUBLE PRECISION,
    anchor_end_lng  DOUBLE PRECISION,
    official        BOOLEAN NOT NULL DEFAULT false,
    created_by      UUID NOT NULL REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Duplicate groups for one place would split its members.
CREATE UNIQUE INDEX uq_community_groups_type_name ON community_groups (type, lower(name));

CREATE TABLE group_members (
    member_id  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id   UUID NOT NULL REFERENCES community_groups(group_id) ON DELETE CASCADE,
    user_id    UUID NOT NULL REFERENCES users(id),
    role       VARCHAR(10) NOT NULL CHECK (role IN ('ADMIN', 'MEMBER')),
    status     VARCHAR(10) NOT NULL CHECK (status IN ('PENDING', 'ACTIVE')),
    joined_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_group_members_group_user UNIQUE (group_id, user_id)
);

CREATE INDEX idx_group_members_user ON group_members (user_id);
