CREATE TABLE incentive_account (
    user_id uuid PRIMARY KEY,
    available_points bigint NOT NULL DEFAULT 0 CHECK (available_points >= 0),
    frozen_points bigint NOT NULL DEFAULT 0 CHECK (frozen_points >= 0),
    reputation_score bigint NOT NULL DEFAULT 0 CHECK (reputation_score >= 0),
    approved_report_count integer NOT NULL DEFAULT 0 CHECK (approved_report_count >= 0),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    CHECK (available_points <= 9223372036854775807 - frozen_points)
);

-- 一次性业务事实与消息信封各自唯一；生产者换 eventId 重投也不能增加通过篇数。
CREATE TABLE incentive_event_consumption (
    consumer_name text NOT NULL,
    event_id uuid NOT NULL,
    business_id uuid NOT NULL,
    first_delivery boolean NOT NULL DEFAULT true,
    consumed_at timestamptz NOT NULL,
    PRIMARY KEY (consumer_name, event_id)
);
CREATE UNIQUE INDEX incentive_event_first_delivery_idx ON incentive_event_consumption (consumer_name, business_id)
    WHERE first_delivery;

CREATE TABLE points_ledger (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES incentive_account(user_id),
    entry_type text NOT NULL CHECK (entry_type IN ('REFERRAL_REWARD','REPORT_BASE','REPORT_EVIDENCE_BONUS',
        'REPORT_MILESTONE_BONUS','SPEECH_RANKING_REWARD','TASK_REWARD','ACTIVITY_REWARD',
        'AUCTION_FREEZE','AUCTION_REFUND','AUCTION_SETTLE_DEDUCT')),
    available_delta bigint NOT NULL,
    frozen_delta bigint NOT NULL,
    available_balance_after bigint NOT NULL CHECK (available_balance_after >= 0),
    frozen_balance_after bigint NOT NULL CHECK (frozen_balance_after >= 0),
    idempotency_key text NOT NULL UNIQUE CHECK (btrim(idempotency_key) <> ''),
    reference_type text NOT NULL,
    reference_id uuid NOT NULL,
    description text NOT NULL,
    occurred_at timestamptz NOT NULL,
    CHECK (CASE entry_type
        WHEN 'AUCTION_FREEZE' THEN frozen_delta > 0 AND available_delta = -frozen_delta
        WHEN 'AUCTION_REFUND' THEN available_delta > 0 AND frozen_delta = -available_delta
        WHEN 'AUCTION_SETTLE_DEDUCT' THEN available_delta = 0 AND frozen_delta < 0
        ELSE available_delta >= 0 AND frozen_delta = 0 END)
);
CREATE INDEX points_ledger_user_time_idx ON points_ledger (user_id, occurred_at DESC, id DESC);

CREATE TABLE reputation_event (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES incentive_account(user_id),
    event_type text NOT NULL CHECK (event_type IN ('REPORT_APPROVED','REPORT_EVIDENCE_VERIFIED','TASK_REWARD')),
    delta bigint NOT NULL CHECK (delta > 0),
    balance_after bigint NOT NULL CHECK (balance_after >= 0),
    idempotency_key text NOT NULL UNIQUE CHECK (btrim(idempotency_key) <> ''),
    reference_type text NOT NULL,
    reference_id uuid NOT NULL,
    description text NOT NULL,
    occurred_at timestamptz NOT NULL
);
CREATE INDEX reputation_event_user_time_idx ON reputation_event (user_id, occurred_at DESC, id DESC);

-- 两本流水各有自己的局部唯一索引；实际插入后登记公共键，也覆盖直接用 SQL 追加的分录。
-- AFTER INSERT 保证 ON CONFLICT DO NOTHING 重放已有分录时不会重复登记。
CREATE TABLE incentive_journal_key (idempotency_key text PRIMARY KEY);
CREATE FUNCTION incentive_register_journal_key() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO incentive_journal_key VALUES (NEW.idempotency_key);
    RETURN NEW;
END;
$$;
CREATE TRIGGER points_register_key AFTER INSERT ON points_ledger
    FOR EACH ROW EXECUTE FUNCTION incentive_register_journal_key();
CREATE TRIGGER reputation_register_key AFTER INSERT ON reputation_event
    FOR EACH ROW EXECUTE FUNCTION incentive_register_journal_key();

-- 修正余额须追加新分录，以保留已展示的历史余额和幂等凭据。
CREATE FUNCTION incentive_preserve_ledger_entry() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'incentive ledger entries are immutable' USING ERRCODE = '23514';
END;
$$;
CREATE TRIGGER incentive_journal_key_append_only BEFORE UPDATE OR DELETE ON incentive_journal_key
    FOR EACH ROW EXECUTE FUNCTION incentive_preserve_ledger_entry();
CREATE TRIGGER points_ledger_append_only BEFORE UPDATE OR DELETE ON points_ledger
    FOR EACH ROW EXECUTE FUNCTION incentive_preserve_ledger_entry();
CREATE TRIGGER reputation_event_append_only BEFORE UPDATE OR DELETE ON reputation_event
    FOR EACH ROW EXECUTE FUNCTION incentive_preserve_ledger_entry();

CREATE TABLE badge_definition (
    code text PRIMARY KEY,
    tier_level integer NOT NULL UNIQUE CHECK (tier_level BETWEEN 1 AND 4),
    name text NOT NULL,
    description text NOT NULL,
    required_reputation bigint NOT NULL UNIQUE CHECK (required_reputation >= 0),
    icon_key text NOT NULL,
    enabled boolean NOT NULL DEFAULT true
);
INSERT INTO badge_definition (code, tier_level, name, description, required_reputation, icon_key) VALUES
    ('MEMBER', 1, '初识', '加入社区即可获得', 0, 'member'),
    ('CONTRIBUTOR', 2, '贡献者', '累计获得 5 点信誉', 5, 'contributor'),
    ('TRUSTED', 3, '可信会员', '累计获得 50 点信誉', 50, 'trusted'),
    ('VETERAN', 4, '资深会员', '累计获得 100 点信誉', 100, 'veteran');

CREATE TABLE incentive_activity (
    id uuid PRIMARY KEY,
    title text NOT NULL, summary text NOT NULL, body text NOT NULL, cover_url text,
    starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL CHECK (ends_at > starts_at),
    publish_status text NOT NULL CHECK (publish_status IN ('DRAFT','PUBLISHED','ARCHIVED')),
    sort_order integer NOT NULL DEFAULT 0,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system'
);
CREATE INDEX incentive_activity_public_idx ON incentive_activity (publish_status, sort_order, starts_at, id);

CREATE TABLE incentive_task (
    id uuid PRIMARY KEY,
    code text NOT NULL UNIQUE,
    title text NOT NULL, description text NOT NULL,
    target_value integer NOT NULL CHECK (target_value > 0),
    reward_points bigint NOT NULL CHECK (reward_points >= 0),
    reward_reputation bigint NOT NULL CHECK (reward_reputation >= 0),
    enabled boolean NOT NULL DEFAULT true, sort_order integer NOT NULL DEFAULT 0,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system'
);
CREATE TABLE user_task_progress (
    user_id uuid NOT NULL, task_id uuid NOT NULL REFERENCES incentive_task(id),
    current_value integer NOT NULL DEFAULT 0 CHECK (current_value >= 0),
    status text NOT NULL CHECK (status IN ('IN_PROGRESS','CLAIMABLE','CLAIMED')),
    claimed_at timestamptz,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(), created_by text NOT NULL DEFAULT 'system',
    modified_at timestamptz NOT NULL DEFAULT now(), modified_by text NOT NULL DEFAULT 'system',
    PRIMARY KEY (user_id, task_id),
    CHECK ((status = 'CLAIMED') = (claimed_at IS NOT NULL))
);

CREATE TABLE speech_daily_stat (
    stat_date date NOT NULL, user_id uuid NOT NULL,
    message_count integer NOT NULL CHECK (message_count >= 0),
    synced_at timestamptz NOT NULL, PRIMARY KEY (stat_date, user_id)
);
CREATE INDEX speech_daily_stat_order_idx ON speech_daily_stat (stat_date, message_count DESC, user_id);
CREATE TABLE speech_daily_ranking (
    stat_date date NOT NULL, user_id uuid NOT NULL,
    rank_position integer NOT NULL CHECK (rank_position > 0),
    message_count integer NOT NULL CHECK (message_count >= 0),
    reward_points bigint NOT NULL CHECK (reward_points >= 0),
    settlement_status text NOT NULL CHECK (settlement_status IN ('UNSETTLED','SETTLED')),
    settled_at timestamptz, PRIMARY KEY (stat_date, user_id),
    UNIQUE (stat_date, rank_position),
    CHECK ((settlement_status = 'SETTLED') = (settled_at IS NOT NULL))
);
CREATE INDEX speech_daily_ranking_user_idx ON speech_daily_ranking (user_id, stat_date DESC);

-- 空榜也有结算日界线，迟到的同步不能改变已完成的分配。
CREATE TABLE speech_settlement_day (
    stat_date date PRIMARY KEY,
    settled_at timestamptz NOT NULL
);
