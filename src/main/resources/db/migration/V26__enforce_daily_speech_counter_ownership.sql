ALTER TABLE speech_daily_stat ADD COLUMN legacy_counter_duplicate boolean NOT NULL DEFAULT false;

-- 只清理未结日已经失效的来源归属。原始计数保留在采集表，日结会按届时的绑定重新同步。
-- 人工采样没有 counter_source，不能因会员换绑而被移走。
DELETE FROM speech_daily_stat s
WHERE s.counter_source IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM speech_settlement_day d WHERE d.stat_date = s.stat_date)
  AND NOT EXISTS (
      SELECT 1 FROM external_identity e JOIN user_account a ON a.id = e.user_id
      WHERE e.provider = 'TELEGRAM' AND e.external_user_id = s.counter_source::text
        AND e.user_id = s.user_id AND a.status = 'ACTIVE'
  );

-- 老版本可能已经将同一来源结算给多人。只标记历史重复行以豁免新索引，保留原始来源、成绩和积分分录。
WITH history AS (
    SELECT s.stat_date, s.user_id,
           row_number() OVER (PARTITION BY s.stat_date, s.counter_source
                              ORDER BY s.message_count DESC, s.synced_at DESC, s.user_id) AS position
    FROM speech_daily_stat s JOIN speech_settlement_day d USING (stat_date)
    WHERE s.counter_source IS NOT NULL
)
UPDATE speech_daily_stat s SET legacy_counter_duplicate = true
FROM history h
WHERE s.stat_date = h.stat_date AND s.user_id = h.user_id AND h.position > 1;

CREATE UNIQUE INDEX speech_daily_stat_counter_idx ON speech_daily_stat (stat_date, counter_source)
    WHERE counter_source IS NOT NULL AND NOT legacy_counter_duplicate;
