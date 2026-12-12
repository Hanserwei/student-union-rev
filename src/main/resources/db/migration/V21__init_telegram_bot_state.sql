-- 未绑定的群成员也能产生统计。只记录计数，同步时才由 identity 解析会员。
CREATE TABLE telegram_bot_speech_counter (
    stat_date date NOT NULL,
    telegram_user_id bigint NOT NULL CHECK (telegram_user_id > 0),
    message_count integer NOT NULL DEFAULT 0 CHECK (message_count >= 0),
    last_message_at timestamptz NOT NULL,
    synced_count integer NOT NULL DEFAULT 0 CHECK (synced_count BETWEEN 0 AND message_count),
    synced_at timestamptz,
    PRIMARY KEY (stat_date, telegram_user_id),
    CHECK (stat_date = (last_message_at AT TIME ZONE 'UTC')::date)
);
CREATE INDEX telegram_bot_speech_pending_idx ON telegram_bot_speech_counter (stat_date, telegram_user_id)
    WHERE synced_count < message_count;

-- 双重绑定防止同一 Telegram 账号解绑再换绑后沿用前一位站内操作者的按钮或输入步骤。
CREATE TABLE telegram_bot_callback_action (
    token_id varchar(32) PRIMARY KEY CHECK (token_id ~ '^[A-Za-z0-9_-]{1,32}$'),
    telegram_user_id bigint NOT NULL CHECK (telegram_user_id > 0),
    operator_id uuid NOT NULL,
    action_type text NOT NULL CHECK (btrim(action_type) <> ''),
    payload_json jsonb NOT NULL,
    idempotency_key text UNIQUE CHECK (btrim(idempotency_key) <> ''),
    consumed_at timestamptz,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    CHECK (expires_at > created_at)
);
CREATE INDEX telegram_bot_callback_expiry_idx ON telegram_bot_callback_action (expires_at);

CREATE TABLE telegram_bot_conversation (
    telegram_user_id bigint PRIMARY KEY CHECK (telegram_user_id > 0),
    operator_id uuid NOT NULL,
    step_type text NOT NULL CHECK (btrim(step_type) <> ''),
    payload_json jsonb NOT NULL,
    expires_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    CHECK (expires_at > updated_at)
);
CREATE INDEX telegram_bot_conversation_expiry_idx ON telegram_bot_conversation (expires_at);

CREATE TABLE telegram_bot_alert_state (
    alert_key text PRIMARY KEY CHECK (btrim(alert_key) <> ''),
    last_fingerprint text NOT NULL CHECK (btrim(last_fingerprint) <> ''),
    last_notified_at timestamptz NOT NULL,
    resolved_at timestamptz
);

CREATE TABLE telegram_bot_polling_cursor (
    bot_key text PRIMARY KEY CHECK (btrim(bot_key) <> ''),
    last_update_id bigint NOT NULL CHECK (last_update_id >= 0),
    updated_at timestamptz NOT NULL DEFAULT now()
);
