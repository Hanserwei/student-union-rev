-- 后台消费者只按此投影关联账目。绑定表的 (user_id, provider) 唯一，停用或未绑定的会员仍各占一行。
CREATE VIEW identity_admin_member_directory AS
SELECT a.id AS user_id, a.username, a.display_name,
       (a.status = 'ACTIVE' AND e.user_id IS NOT NULL) AS active_telegram_member
FROM user_account a
LEFT JOIN external_identity e ON e.user_id = a.id AND e.provider = 'TELEGRAM';
