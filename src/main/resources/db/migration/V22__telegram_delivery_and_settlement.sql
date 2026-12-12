-- 采集版本取不可回退的累计数。人工统计和既有快照没有 Bot 来源标识。
ALTER TABLE speech_daily_stat ADD COLUMN counter_source bigint;
ALTER TABLE telegram_bot_speech_counter ADD COLUMN finalized_at timestamptz;
DROP INDEX telegram_bot_speech_pending_idx;
CREATE INDEX telegram_bot_speech_pending_idx ON telegram_bot_speech_counter (stat_date, telegram_user_id)
    WHERE synced_count < message_count AND finalized_at IS NULL;
CREATE INDEX telegram_bot_speech_open_idx ON telegram_bot_speech_counter (stat_date) WHERE finalized_at IS NULL;
CREATE INDEX telegram_bot_speech_retention_idx ON telegram_bot_speech_counter (finalized_at)
    WHERE finalized_at IS NOT NULL;

-- 群内编号在接收日期变化后仍标识同一条消息，去重记录不保存正文。
CREATE TABLE telegram_bot_group_receipt (
    bot_key text NOT NULL,
    chat_id bigint NOT NULL,
    message_id bigint NOT NULL,
    received_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (bot_key, chat_id, message_id)
);
CREATE INDEX telegram_bot_group_receipt_age_idx ON telegram_bot_group_receipt (received_at);

-- 操作员的私聊更新与站内写入同事务确认。批量运维有独立提交点，保留核对状态。
CREATE TABLE telegram_bot_update_receipt (
    bot_key text NOT NULL,
    update_id bigint NOT NULL,
    operator_id uuid NOT NULL,
    status text NOT NULL DEFAULT 'DONE' CHECK (status IN ('DONE', 'REJECTED', 'RUNNING', 'REVIEW')),
    trace_id text NOT NULL,
    telegram_user_id bigint NOT NULL,
    message_id bigint,
    action_target uuid,
    result_version bigint,
    CHECK ((action_target IS NULL) = (result_version IS NULL)),
    CHECK (action_target IS NULL OR message_id IS NOT NULL),
    completed_batches integer NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (bot_key, update_id)
);
CREATE INDEX telegram_bot_direct_order_idx ON telegram_bot_update_receipt
    (bot_key, telegram_user_id, action_target, message_id) WHERE action_target IS NOT NULL;
CREATE INDEX telegram_bot_update_age_idx ON telegram_bot_update_receipt (created_at);

ALTER TABLE telegram_bot_conversation ADD COLUMN step_id uuid NOT NULL DEFAULT gen_random_uuid();

-- 仅重新发布时分配新的批次。撤稿、编辑使旧批次失效，置顶不改变批次。
ALTER TABLE announcement ADD COLUMN publication_id uuid;

-- 投递事实与短期消息载荷分开。已清理的终态消息仍由原始事件键防重。
CREATE TABLE telegram_bot_notified_event (
    event_type text NOT NULL,
    event_id uuid NOT NULL,
    PRIMARY KEY (event_type, event_id)
);
CREATE TABLE telegram_bot_delivery (
    id uuid PRIMARY KEY,
    bot_key text NOT NULL,
    event_type text NOT NULL,
    event_id uuid NOT NULL,
    chat_id bigint NOT NULL CHECK (chat_id <> 0),
    review_city varchar(16),
    announcement_id uuid,
    card jsonb NOT NULL,
    due_at timestamptz NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    status text NOT NULL DEFAULT 'READY' CHECK (status IN ('READY', 'SENDING', 'SENT', 'SKIPPED', 'REVIEW')),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (event_type, event_id, chat_id),
    FOREIGN KEY (event_type, event_id) REFERENCES telegram_bot_notified_event
);
CREATE INDEX telegram_bot_delivery_due_idx ON telegram_bot_delivery (bot_key, due_at, id) WHERE status = 'READY';
CREATE INDEX telegram_bot_delivery_updated_idx ON telegram_bot_delivery (status, updated_at);

-- 租约与真正送达分离，每次重新认领更换代次，保留本轮已经成功的收件人。
ALTER TABLE telegram_bot_alert_state
    ALTER COLUMN last_notified_at DROP NOT NULL,
    ADD COLUMN generation uuid NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN lease_until timestamptz,
    ADD COLUMN delivered bigint[] NOT NULL DEFAULT '{}';

-- 过期卡片可物理删除，调账业务键长期保留且不携带理由、目标和按钮令牌。
CREATE TABLE telegram_bot_adjustment_key (idempotency_key text PRIMARY KEY);
INSERT INTO telegram_bot_adjustment_key (idempotency_key)
SELECT idempotency_key FROM telegram_bot_callback_action WHERE idempotency_key IS NOT NULL;
