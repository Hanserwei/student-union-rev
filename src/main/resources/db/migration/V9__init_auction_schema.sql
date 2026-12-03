CREATE TABLE auction_session (
    id uuid PRIMARY KEY,
    title text NOT NULL CHECK (btrim(title) <> ''),
    item_description text NOT NULL, rules_text text NOT NULL, notice_text text NOT NULL, cover_url text,
    starting_price bigint NOT NULL DEFAULT 200 CHECK (starting_price > 0),
    min_bid_increment bigint NOT NULL DEFAULT 100 CHECK (min_bid_increment > 0),
    anti_sniping_window_seconds integer NOT NULL DEFAULT 60 CHECK (anti_sniping_window_seconds >= 0),
    extension_step_seconds integer NOT NULL DEFAULT 30 CHECK (extension_step_seconds >= 0),
    max_total_extension_seconds integer NOT NULL DEFAULT 300 CHECK (max_total_extension_seconds >= 0),
    reward_qualification_code text NOT NULL DEFAULT 'SAPPER',
    reward_qualification_name text NOT NULL DEFAULT '工兵',
    starts_at timestamptz NOT NULL, scheduled_ends_at timestamptz NOT NULL,
    effective_ends_at timestamptz NOT NULL CHECK (effective_ends_at >= scheduled_ends_at),
    total_extended_seconds integer NOT NULL DEFAULT 0
        CHECK (total_extended_seconds BETWEEN 0 AND max_total_extension_seconds),
    status text NOT NULL CHECK (status IN ('SCHEDULED','ACTIVE','SETTLED','CANCELLED')),
    highest_bid_amount bigint, highest_bidder_user_id uuid REFERENCES user_account(id),
    bid_count integer NOT NULL DEFAULT 0 CHECK (bid_count >= 0),
    settled_at timestamptz, version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    CHECK (starts_at < scheduled_ends_at),
    CHECK (effective_ends_at = scheduled_ends_at + total_extended_seconds * interval '1 second'),
    CHECK ((status = 'SETTLED') = (settled_at IS NOT NULL)),
    CHECK ((bid_count > 0) = (highest_bid_amount IS NOT NULL)),
    CHECK ((bid_count > 0) = (highest_bidder_user_id IS NOT NULL)),
    CHECK (highest_bid_amount >= starting_price)
);
CREATE INDEX auction_session_due_idx ON auction_session(status, effective_ends_at);

CREATE TABLE auction_bid (
    id uuid PRIMARY KEY, auction_id uuid NOT NULL REFERENCES auction_session(id),
    bidder_user_id uuid NOT NULL REFERENCES user_account(id),
    bid_amount bigint NOT NULL CHECK (bid_amount > 0),
    incremental_freeze_amount bigint NOT NULL CHECK (incremental_freeze_amount BETWEEN 1 AND bid_amount),
    triggered_extension_seconds integer NOT NULL CHECK (triggered_extension_seconds >= 0),
    placed_at timestamptz NOT NULL,
    UNIQUE (auction_id, bid_amount)
);
CREATE INDEX auction_bid_board_idx ON auction_bid(auction_id, bid_amount DESC, placed_at ASC, id DESC);

CREATE TABLE auction_participant_hold (
    auction_id uuid NOT NULL REFERENCES auction_session(id), user_id uuid NOT NULL REFERENCES user_account(id),
    highest_bid_amount bigint NOT NULL CHECK (highest_bid_amount > 0),
    frozen_points bigint NOT NULL CHECK (frozen_points >= 0),
    settlement_state text NOT NULL CHECK (settlement_state IN ('HELD','SETTLED_WINNER','REFUNDED')),
    settled_at timestamptz, version bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (auction_id, user_id),
    CHECK ((settlement_state = 'HELD' AND settled_at IS NULL AND frozen_points = highest_bid_amount)
        OR (settlement_state <> 'HELD' AND settled_at IS NOT NULL AND frozen_points = 0))
);
CREATE INDEX auction_participant_state_idx ON auction_participant_hold(user_id, settlement_state, auction_id);

CREATE TABLE auction_qualification (
    id uuid PRIMARY KEY, auction_id uuid NOT NULL UNIQUE REFERENCES auction_session(id),
    user_id uuid NOT NULL REFERENCES user_account(id),
    qualification_code text NOT NULL, qualification_name text NOT NULL, granted_at timestamptz NOT NULL,
    FOREIGN KEY (auction_id, user_id) REFERENCES auction_participant_hold(auction_id, user_id)
);
