-- 从 postgres 库读取，采样事务不会增加被测库的提交计数。
SELECT a.active, a.idle, a.idle_in_transaction, d.xact_commit, d.xact_rollback, d.temp_files, d.temp_bytes,
       pg_wal_lsn_diff(pg_current_wal_insert_lsn(), '0/0')::bigint
FROM pg_stat_database d
CROSS JOIN LATERAL (
    SELECT count(*) FILTER (WHERE state = 'active') AS active,
           count(*) FILTER (WHERE state = 'idle') AS idle,
           count(*) FILTER (WHERE state IN ('idle in transaction', 'idle in transaction (aborted)')) AS idle_in_transaction
    FROM pg_stat_activity WHERE datname = d.datname AND backend_type = 'client backend'
) a
WHERE d.datname = 'student_union_perf' AND current_setting('student_union.benchmark', true) = 'transfer-v1';
