-- 保留历史分录及其分类，仅扩展新规则可记入的奖励类型。
ALTER TABLE points_ledger DROP CONSTRAINT points_ledger_entry_type_check;
ALTER TABLE points_ledger ADD CONSTRAINT points_ledger_entry_type_check CHECK (entry_type IN (
    'REFERRAL_REWARD','REPORT_BASE','REPORT_EVIDENCE_BONUS','REPORT_MILESTONE_BONUS',
    'SPEECH_RANKING_REWARD','TASK_REWARD','ACTIVITY_REWARD',
    'AUCTION_FREEZE','AUCTION_REFUND','AUCTION_SETTLE_DEDUCT',
    'REPORT_MEDIA_BONUS','REPORT_REPUTATION_BONUS','REPUTATION_MILESTONE'
));
CREATE INDEX points_ledger_referral_owner_idx ON points_ledger (user_id)
    INCLUDE (available_delta) WHERE entry_type='REFERRAL_REWARD';
