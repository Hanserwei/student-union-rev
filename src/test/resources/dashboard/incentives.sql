INSERT INTO incentive_account(user_id, available_points, frozen_points) VALUES
    (gen_random_uuid(), 80, 20), (gen_random_uuid(), 50, 10);
INSERT INTO incentive_activity(id, title, summary, body, starts_at, ends_at, publish_status)
SELECT gen_random_uuid(), '活动', '摘要', '正文', starts_at::timestamptz, ends_at::timestamptz, status
FROM (VALUES
    ('2026-03-04 00:00Z', '2026-03-05 00:00Z', 'PUBLISHED'),
    ('2026-03-03 00:00Z', '2026-03-04 00:00Z', 'PUBLISHED'),
    ('2026-03-03 00:00Z', '2026-03-05 00:00Z', 'DRAFT')
) a(starts_at, ends_at, status);
INSERT INTO incentive_task(id, code, title, description, target_value, reward_points, reward_reputation, enabled)
VALUES (gen_random_uuid(),'one','任务','说明',1,10,0,true), (gen_random_uuid(),'two','任务','说明',1,10,0,false);

-- 两人同日的采样只形成一个待结算日，当日采样和已经结算的历史日均不计入。
INSERT INTO speech_daily_stat(stat_date, user_id, message_count, synced_at)
SELECT stat_date::date, gen_random_uuid(), 3, '2026-03-04 00:00Z'
FROM (VALUES ('2026-03-01'), ('2026-03-01'), ('2026-03-02'), ('2026-03-03'), ('2026-03-04')) d(stat_date);
INSERT INTO speech_settlement_day(stat_date, settled_at) VALUES ('2026-03-02','2026-03-03 00:05Z');
