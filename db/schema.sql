BEGIN;

CREATE TABLE users (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    login text NOT NULL UNIQUE CHECK (btrim(login) <> ''),
    referral_code text NOT NULL UNIQUE CHECK (referral_code ~ '^[A-Z0-9]{8}$')
);

CREATE TABLE referrals (
    invitee_id bigint PRIMARY KEY REFERENCES users (id),
    inviter_id bigint NOT NULL REFERENCES users (id),
    CHECK (inviter_id <> invitee_id)
);

CREATE INDEX referrals_by_inviter ON referrals (inviter_id, invitee_id);

CREATE TABLE friend_requests (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sender_id bigint NOT NULL REFERENCES users (id),
    recipient_id bigint NOT NULL REFERENCES users (id),
    status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'rejected', 'cancelled')),
    CHECK (sender_id <> recipient_id)
);

CREATE UNIQUE INDEX one_pending_request_per_pair
    ON friend_requests (LEAST(sender_id, recipient_id), GREATEST(sender_id, recipient_id))
    WHERE status = 'pending';

CREATE INDEX pending_requests_by_recipient ON friend_requests (recipient_id, id) WHERE status = 'pending';

CREATE TABLE friendships (
    user_low bigint REFERENCES users (id),
    user_high bigint REFERENCES users (id),
    PRIMARY KEY (user_low, user_high),
    CHECK (user_low < user_high)
);

CREATE INDEX friendships_by_high_user ON friendships (user_high);

COMMIT;
