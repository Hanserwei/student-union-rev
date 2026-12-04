-- 上传头像只接受本站公开图片端点；保留历史 HTTPS 头像及无头像账号。
ALTER TABLE user_account DROP CONSTRAINT user_account_avatar_url_check,
    ADD CONSTRAINT user_account_avatar_url_check CHECK (
        avatar_url ~* '^https://[^/@?#]+([/?#]|$)' OR
        avatar_url ~ '^/api/v1/public/avatars/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    );

CREATE TABLE user_avatar_image (
    user_id uuid PRIMARY KEY REFERENCES user_account ON DELETE CASCADE,
    image_id uuid NOT NULL UNIQUE,
    png bytea NOT NULL CHECK (octet_length(png) BETWEEN 1 AND 524288)
);

-- 旧行尚无签发时间，分别用绑定时间、回流创建时间作为有效基线。
ALTER TABLE external_identity ADD COLUMN photo_auth_date timestamptz;
ALTER TABLE telegram_pending_binding ADD COLUMN photo_auth_date timestamptz;
