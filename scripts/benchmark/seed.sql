\set ON_ERROR_STOP on
BEGIN;
SET LOCAL TIME ZONE 'UTC';
DO $guard$
BEGIN
    IF current_database() <> 'student_union_perf' OR current_user <> 'student_union_perf'
        OR current_setting('student_union.benchmark', true) IS DISTINCT FROM 'transfer-v1' THEN
        RAISE EXCEPTION '需要专属压测实例';
    END IF;
    -- 审计是追加表。每次在空基线生成，误重跑直接失败，避免破坏已有实验。
    IF EXISTS (SELECT FROM admin_audit_log) OR EXISTS (SELECT FROM external_identity)
        OR EXISTS (SELECT FROM speech_daily_stat) OR EXISTS (SELECT FROM admin_data_transfer_job) THEN
        RAISE EXCEPTION '压测基线已有记录，请先停止应用并执行 db.sh reset';
    END IF;
END
$guard$;

INSERT INTO user_account (id, username, display_name, invite_code, status, created_at, modified_at)
SELECT md5('perf/member/' || i)::uuid, 'perf_' || i, '测试会员 Member ' || i, 'PERF' || i, 'ACTIVE',
       timestamptz '2023-12-01 UTC', timestamptz '2023-12-01 UTC'
FROM generate_series(1, :'members'::int) g(i);

INSERT INTO user_role (user_id, role)
SELECT md5('perf/member/' || i)::uuid, 'MEMBER' FROM generate_series(1, :'members'::int) g(i);

INSERT INTO external_identity (id, user_id, provider, external_user_id, external_username, external_display_name,
                               verified_at, created_at, modified_at)
SELECT md5('perf/binding/' || i)::uuid, md5('perf/member/' || i)::uuid, 'TELEGRAM',
       (7000000000 + i)::text, 'perf_' || i, '压测 Member ' || i,
       timestamptz '2023-12-02 UTC', timestamptz '2023-12-02 UTC', timestamptz '2023-12-02 UTC'
FROM generate_series(1, :'members'::int) g(i);

-- 偶数会员已有零点快照，首日有效输入同时覆盖 INSERT 和较新时间的 UPDATE。
INSERT INTO speech_daily_stat (stat_date, user_id, message_count, synced_at)
SELECT date '2024-01-01', md5('perf/member/' || i)::uuid, 0, timestamptz '2024-01-01 00:00:00 UTC'
FROM generate_series(2, :'members'::int, 2) g(i);

INSERT INTO admin_audit_log (id, actor_user_id, actor_roles, module, action, target_type, target_id,
                             city_code, reason, detail_json, trace_id, occurred_at)
SELECT md5('perf/audit/' || i)::uuid, md5('perf/operator/' || (i % 61))::uuid,
       CASE WHEN i % 3 = 0 THEN ARRAY['MEMBER', 'REVIEWER', 'ADMIN'] ELSE ARRAY['MEMBER', 'ADMIN'] END,
       'catalog', CASE WHEN i % 20 = 0 THEN 'LISTING_REAL_SHOTS_REORDERED' ELSE 'LISTING_UPDATED' END, 'LISTING',
       CASE WHEN i % 100 = 0 THEN '=SUM(A1:A2)' ELSE '档案 Listing-' || i END,
       (ARRAY['cd', 'cq', 'sh', 'hz'])[1 + i % 4], '核对资料 / reviewed ' || i,
       -- 每二十条包含一次 96 个素材的重排。独立 UUID 使长 JSON 保留真实的存储成本。
       CASE WHEN i % 20 = 0 THEN jsonb_build_object('version', i % 19, 'reorderedCount', 96,
           'orderedMediaIds', (SELECT jsonb_agg(md5(i || '/media/' || n)::uuid ORDER BY n)
                               FROM generate_series(1, 96) m(n)))
           ELSE jsonb_build_object('version', i % 19, 'title', '档案 review ' || i) END,
       md5('perf/trace/' || i)::uuid::text,
       timestamptz '2024-01-01 UTC' + interval '1 second' *
           ((('x' || left(md5('time/' || i), 8))::bit(32)::bigint) % 31536000)
FROM generate_series(1, :'rows'::int) g(i);
COMMIT;

VACUUM (ANALYZE) user_account, user_role, external_identity, speech_daily_stat, admin_audit_log;
SELECT (SELECT count(*) FROM admin_audit_log) AS audit_rows,
       (SELECT count(*) FROM admin_audit_log WHERE target_id = '=SUM(A1:A2)') AS formula_rows,
       (SELECT count(*) FROM external_identity) AS bindings, (SELECT count(*) FROM speech_daily_stat) AS baseline_stats;
