INSERT INTO incentive_account(user_id)
VALUES ('a5ac0000-0000-0000-0000-000000000001');

INSERT INTO points_ledger(id,user_id,entry_type,available_delta,frozen_delta,available_balance_after,
                         frozen_balance_after,idempotency_key,reference_type,reference_id,description,occurred_at)
VALUES (gen_random_uuid(),'a5ac0000-0000-0000-0000-000000000001','MANUAL_DEBIT',-1,0,0,0,
        'manual-adj:test-points','INCENTIVE_ACCOUNT','a5ac0000-0000-0000-0000-000000000001','管理员调账：核对',now());

INSERT INTO reputation_event(id,user_id,event_type,delta,balance_after,idempotency_key,reference_type,
                             reference_id,description,occurred_at)
VALUES (gen_random_uuid(),'a5ac0000-0000-0000-0000-000000000001','MANUAL_DEBIT',-1,0,
        'manual-adj:test-rep','INCENTIVE_ACCOUNT','a5ac0000-0000-0000-0000-000000000001','管理员调账：核对',now());
