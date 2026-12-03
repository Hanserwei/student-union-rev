CREATE TABLE user_account (
    id uuid PRIMARY KEY,
    username varchar(32) NOT NULL CHECK (length(username) >= 3 AND username = btrim(username)),
    display_name text NOT NULL CHECK (btrim(display_name) <> ''),
    avatar_url text CHECK (avatar_url ~* '^https://[^/@?#]+([/?#]|$)'),
    invite_code varchar(32) NOT NULL UNIQUE CHECK (invite_code ~ '^[A-Z0-9]+$'),
    status text NOT NULL CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system'
);
CREATE UNIQUE INDEX user_account_username_lower_idx ON user_account(lower(username));

CREATE TABLE user_role (
    user_id uuid NOT NULL REFERENCES user_account,
    role text NOT NULL CHECK (role IN ('MEMBER','REVIEWER','ADMIN')),
    PRIMARY KEY(user_id, role)
);
CREATE TABLE user_credential (
    user_id uuid PRIMARY KEY REFERENCES user_account,
    password_hash text NOT NULL,
    password_updated_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system'
);
CREATE TABLE external_identity (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES user_account,
    provider text NOT NULL CHECK (provider = 'TELEGRAM'),
    external_user_id text NOT NULL CHECK (external_user_id ~ '^[1-9][0-9]{0,19}$'),
    external_username text, external_display_name text NOT NULL, external_avatar_url text,
    verified_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    UNIQUE(provider, external_user_id), UNIQUE(user_id, provider)
);
CREATE TABLE telegram_auth_replay_guard (
    payload_hash char(64) PRIMARY KEY CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    external_user_id text NOT NULL, auth_date timestamptz NOT NULL, expires_at timestamptz NOT NULL
);
CREATE INDEX telegram_replay_expires_idx ON telegram_auth_replay_guard(expires_at);
CREATE TABLE telegram_pending_binding (
    id uuid PRIMARY KEY, token_hash char(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    external_user_id text NOT NULL, external_username text, external_display_name text NOT NULL,
    external_avatar_url text, expires_at timestamptz NOT NULL, consumed_at timestamptz, created_at timestamptz NOT NULL
);
CREATE INDEX telegram_pending_expires_idx ON telegram_pending_binding(expires_at);
CREATE TABLE user_session (
    id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES user_account,
    token_hash char(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    created_at timestamptz NOT NULL, expires_at timestamptz NOT NULL, last_seen_at timestamptz NOT NULL,
    revoked_at timestamptz, user_agent text, ip_address text
);
CREATE INDEX user_session_validity_idx ON user_session(user_id, revoked_at, expires_at);
CREATE TABLE user_favorite (
    user_id uuid NOT NULL REFERENCES user_account, listing_id uuid NOT NULL,
    city_code varchar(16) NOT NULL CHECK (city_code ~ '^[a-z0-9]{1,16}$'), created_at timestamptz NOT NULL,
    PRIMARY KEY(user_id, listing_id)
);
CREATE INDEX user_favorite_recent_idx ON user_favorite(user_id, created_at DESC, listing_id DESC);
CREATE TABLE user_referral (
    id uuid PRIMARY KEY, inviter_user_id uuid NOT NULL REFERENCES user_account,
    invitee_user_id uuid NOT NULL UNIQUE REFERENCES user_account, invite_code_used varchar(32) NOT NULL,
    status text NOT NULL CHECK (status IN ('PENDING_TELEGRAM_BINDING','QUALIFIED')), qualified_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    CHECK (inviter_user_id <> invitee_user_id),
    CHECK ((status = 'QUALIFIED') = (qualified_at IS NOT NULL))
);
CREATE INDEX user_referral_status_idx ON user_referral(inviter_user_id, status, created_at DESC);
