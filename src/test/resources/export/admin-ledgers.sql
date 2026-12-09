-- 管理附件只允许读取列出的操作元数据；相同对象在右侧时间边界还有一笔审计。
INSERT INTO admin_audit_log(id, actor_user_id, actor_roles, module, action, target_type, target_id,
                           city_code, reason, detail_json, trace_id, occurred_at)
SELECT gen_random_uuid(), '30000000-0000-0000-0000-000000000001', ARRAY['ADMIN'], 'media', 'EXPORT_FIXTURE',
       'MEDIA_PROCESSING_JOB', 'job-1', 'cd', 'non-exportable-reason', '{"note":"non-exportable-detail"}',
       'trace-' || n, '2026-04-01T00:00Z'::timestamptz + n * interval '1 hour'
FROM generate_series(0, 1) n;

INSERT INTO media_asset(id, access_level, storage_scope, object_key, content_type, size_bytes, sha256,
                        processing_status, claim_token_hash, city_code, retention_expires_at)
VALUES ('40000000-0000-0000-0000-000000000001', 'PRIVATE_REVIEW_EVIDENCE', 'private-review-evidence',
        '/private/non-exportable-evidence', 'image/png', 1, repeat('c', 64), 'PENDING', repeat('b', 64), 'cd', now() + interval '1 day');
INSERT INTO media_access_audit_log(id, asset_id, actor_roles, city_code, action, granted, reason, trace_id, occurred_at)
SELECT gen_random_uuid(), '40000000-0000-0000-0000-000000000001', ARRAY['REVIEWER'], 'cd', 'READ_CONTENT', granted,
       'non-exportable-access-reason', 'access-' || granted, '2026-04-01T08:00:00+08:00'
FROM (VALUES (true), (false)) sample(granted);

INSERT INTO reviewer_city_grant(user_id, city_code) SELECT id, 'cd' FROM user_account WHERE username='alice';
INSERT INTO external_identity(id, user_id, provider, external_user_id, external_username, external_display_name, verified_at)
SELECT gen_random_uuid(), id, 'TELEGRAM', '9381514567', 'non-exportable-contact', '外部昵称', now()
FROM user_account WHERE username='alice';
INSERT INTO user_credential(user_id, password_hash, password_updated_at)
SELECT id, 'non-exportable-password-digest', now() FROM user_account WHERE username='alice';
INSERT INTO user_session(id, user_id, token_hash, created_at, expires_at, last_seen_at)
SELECT gen_random_uuid(), id, repeat('a', 64), now(), now() + interval '1 day', now()
FROM user_account WHERE username='alice';
UPDATE user_account SET display_name='=公式' WHERE username='alice';

INSERT INTO auction_session(id, title, item_description, rules_text, notice_text, starts_at, scheduled_ends_at,
                           effective_ends_at, status, settled_at)
SELECT gen_random_uuid(), '资格-' || username, 'non-exportable-description', '规则', '公告', '2026-03-01T00:00Z',
       '2026-03-02T00:00Z', '2026-03-02T00:00Z', 'SETTLED', '2026-03-02T00:00Z'
FROM user_account WHERE username IN ('alice', 'carol');
INSERT INTO auction_participant_hold(auction_id, user_id, highest_bid_amount, frozen_points, settlement_state, settled_at)
SELECT a.id, u.id, 200, 0, 'SETTLED_WINNER', a.settled_at FROM auction_session a
JOIN user_account u ON a.title='资格-' || u.username;
INSERT INTO auction_qualification(id, auction_id, user_id, qualification_code, qualification_name, granted_at)
SELECT gen_random_uuid(), auction_id, user_id, 'SAPPER', '工兵', settled_at FROM auction_participant_hold;

INSERT INTO speech_daily_stat(stat_date, user_id, message_count, synced_at)
SELECT '2026-03-04', id, CASE WHEN username='alice' THEN 7 ELSE 12 END, '2026-03-04T16:00Z'
FROM user_account WHERE username IN ('alice', 'carol');
INSERT INTO speech_settlement_day(stat_date, settled_at) VALUES ('2026-03-03', '2026-03-04T00:05Z');
INSERT INTO speech_daily_ranking(stat_date, user_id, rank_position, message_count, reward_points, settlement_status, settled_at)
SELECT '2026-03-03', id, 1, 42, 100, 'SETTLED', '2026-03-04T00:05Z' FROM user_account WHERE username='bobby';

INSERT INTO listing_contact(listing_id, channel, display_label, external_url, available)
SELECT id, 'WECHAT', 'non-exportable-label', 'https://contact.example.org/non-exportable-link', true
FROM listing WHERE city_code='cd' AND display_code='A1';
