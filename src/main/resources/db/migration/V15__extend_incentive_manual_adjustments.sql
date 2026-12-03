-- 只扩展分类和记账方向；历史分录、余额底线、全局业务键以及只追加触发器继续生效。
ALTER TABLE points_ledger
    DROP CONSTRAINT points_ledger_entry_type_check,
    DROP CONSTRAINT points_ledger_check,
    ADD CONSTRAINT points_ledger_entry_type_check CHECK (entry_type IN (
        'REFERRAL_REWARD','REPORT_BASE','REPORT_EVIDENCE_BONUS','REPORT_MILESTONE_BONUS',
        'SPEECH_RANKING_REWARD','TASK_REWARD','ACTIVITY_REWARD','AUCTION_FREEZE','AUCTION_REFUND',
        'AUCTION_SETTLE_DEDUCT','REPORT_MEDIA_BONUS','REPORT_REPUTATION_BONUS','REPUTATION_MILESTONE',
        'MANUAL_CREDIT','MANUAL_DEBIT')),
    ADD CONSTRAINT points_ledger_check CHECK (CASE entry_type
        WHEN 'AUCTION_FREEZE' THEN frozen_delta > 0 AND available_delta = -frozen_delta
        WHEN 'AUCTION_REFUND' THEN available_delta > 0 AND frozen_delta = -available_delta
        WHEN 'AUCTION_SETTLE_DEDUCT' THEN available_delta = 0 AND frozen_delta < 0
        WHEN 'MANUAL_CREDIT' THEN available_delta > 0 AND frozen_delta = 0
        WHEN 'MANUAL_DEBIT' THEN available_delta < 0 AND frozen_delta = 0
        ELSE available_delta >= 0 AND frozen_delta = 0 END);

ALTER TABLE reputation_event
    DROP CONSTRAINT reputation_event_event_type_check,
    DROP CONSTRAINT reputation_event_delta_check,
    ADD CONSTRAINT reputation_event_event_type_check CHECK (event_type IN (
        'REPORT_APPROVED','REPORT_EVIDENCE_VERIFIED','TASK_REWARD','MANUAL_CREDIT','MANUAL_DEBIT')),
    ADD CONSTRAINT reputation_event_delta_check CHECK (CASE event_type
        WHEN 'MANUAL_DEBIT' THEN delta < 0 ELSE delta > 0 END);

ALTER TABLE badge_definition
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN modified_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN modified_by text NOT NULL DEFAULT 'system';
