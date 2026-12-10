INSERT INTO user_account (id, username, display_name, invite_code, status)
SELECT gen_random_uuid(), 'speaker' || n, '会员' || n, 'S' || n, 'ACTIVE' FROM generate_series(1, 5003) AS n;

INSERT INTO external_identity (id, user_id, provider, external_user_id, external_display_name, verified_at)
SELECT gen_random_uuid(), id, 'TELEGRAM', substr(username, 8), display_name, now() FROM user_account;

INSERT INTO speech_settlement_day (stat_date, settled_at) VALUES ('2019-12-31', now());
