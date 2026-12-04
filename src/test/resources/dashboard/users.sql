INSERT INTO user_account(id, username, display_name, invite_code, status, created_at) VALUES
    ('30000000-0000-0000-0000-000000000001','alice','甲','INV1','ACTIVE','2026-03-01 00:00Z'),
    ('30000000-0000-0000-0000-000000000002','bobby','乙','INV2','SUSPENDED','2026-03-03 00:00Z'),
    ('30000000-0000-0000-0000-000000000003','carol','丙','INV3','ACTIVE','2026-03-03 23:00Z');
INSERT INTO user_role(user_id, role)
SELECT id, r.role FROM user_account CROSS JOIN (VALUES ('MEMBER'),('REVIEWER'),('ADMIN')) r(role)
WHERE r.role = 'MEMBER' OR (username='alice') OR (username='bobby' AND r.role='REVIEWER');

INSERT INTO external_identity(id, user_id, provider, external_user_id, external_display_name, verified_at)
SELECT gen_random_uuid(), id, 'TELEGRAM', '123', '会员', created_at FROM user_account WHERE username='carol';

INSERT INTO user_referral(id, inviter_user_id, invitee_user_id, invite_code_used, status, qualified_at)
SELECT gen_random_uuid(), inviter.id, invitee.id, inviter.invite_code,
    CASE WHEN invitee.username='carol' THEN 'QUALIFIED' ELSE 'PENDING_TELEGRAM_BINDING' END,
    CASE WHEN invitee.username='carol' THEN invitee.created_at END
FROM user_account inviter JOIN user_account invitee ON invitee.id <> inviter.id WHERE inviter.username='alice';
