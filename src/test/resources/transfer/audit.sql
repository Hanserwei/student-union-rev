INSERT INTO admin_audit_log (id, actor_user_id, actor_roles, module, action, target_type, target_id, trace_id, occurred_at)
SELECT gen_random_uuid(), gen_random_uuid(), ARRAY['ADMIN'], 'transfer-fixture', 'TEST', 'SAMPLE', n::text, 'fixture',
       TIMESTAMPTZ '2020-01-01 00:00Z' + (n % 4) * INTERVAL '1 second'
FROM generate_series(1, 5003) AS n;
